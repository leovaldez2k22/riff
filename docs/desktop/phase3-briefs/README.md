# Phase 3 task briefs (recovery R3)

Written 15 November 2026 against `desktop/foundation`. The briefs cover every task of Phase 3 in [the recovery audit](../recovery-audit-2026-11-11.md#phase-3-design-system-desktop-ergonomics-and-the-phones-0400-changes) except the release tasks R3.12 to R3.14. They are numbered in the order they should be done.

Each brief is handed to a model on its own, together with this page, and is written for a model that hasn't seen this project before. They are deliberately more explicit than the Phase 2 briefs. They name:

- the exact functions to read on the phone, and how to read them
- the desktop code as it was on 15 November, with line numbers
- the names of new functions and files
- the test cases to port
- what to draw in the offscreen gallery

**Read this page first, every time.**

**16 November 2026:** Steps 20–23 are superseded by [the Phase 4 briefs](../phase4-briefs/README.md), built on the owner's [design vision](../design-vision-2026-11-16.md). Don't start them. Phase 4 reuses this page's rules, commands and shorthand. It holds the rules every brief relies on and doesn't repeat.

## Order

| Step | Task | Brief | Waits for | Difficulty |
|---|---|---|---|---|
| **A. Phone 0.40.0 behaviour** |||||
| 1 | R3.15 | [Queue: autoplay mark, Add to queue moves a queued song, Refresh suggestions](01-R3.15-queue-actions.md) | — | Medium |
| 2 | R3.16 | [Queue time left](02-R3.16-queue-time-left.md) | Step 1 | Easy |
| 3 | R3.17 | [Seek bar: loaded layer and lyric while dragging](03-R3.17-seek-bar.md) | — | Medium |
| 4 | R3.18 | [Player and Home polish](04-R3.18-player-home-polish.md) | — | Easy |
| 5 | R3.19 | [Dock status line, search keeps results, keyboard check](05-R3.19-dock-status-search.md) | — | Medium |
| 6 | R3.20 | [Correctness ports (Batches A, B, D6) and the dead glass rule](06-R3.20-correctness-ports.md) | — | Hard |
| 7 | R3.21 | [Parity register and watched ports for 0.40.0](07-R3.21-register.md) | Steps 1–6 | Easy |
| **B. Design system** |||||
| 8 | R3.4 | [Glass defaults, tokens and accents](08-R3.4-tokens.md) | — | Medium |
| 9 | R3.1 | [The control kit](09-R3.1-control-kit.md) | Step 8 | Medium |
| 10 | R3.2 | [Settings rows](10-R3.2-settings-rows.md) | Step 9 | Medium |
| 11 | R3.3 | [Move every screen to the kit](11-R3.3-migrate-screens.md) | Step 10 | Easy, long |
| 12 | R3.5 | [Sidebar](12-R3.5-sidebar.md) | Step 11 | Medium |
| 13 | R3.6 | [Library tabs](13-R3.6-library-tabs.md) | Step 11 | Medium |
| 14 | R3.7 | [Songs table](14-R3.7-songs-table.md) | Step 13 | Medium |
| 15 | R3.8 | [Full player layout](15-R3.8-full-player.md) | Step 11 | Medium |
| 16 | R3.9 | [Shelves](16-R3.9-shelves.md) | Step 11 | Easy |
| 17 | R3.10 | [Title bar Back and Forward](17-R3.10-title-bar.md) | Step 11 | Easy |
| 18 | R3.11 | [Design lint](18-R3.11-design-lint.md) | Steps 8–17 | Medium |
| **C. Kyant glass** (owner gate at Step 19) |||||
| 19 | R3.22 | [Kyant dependency and spike](19-R3.22-kyant-spike.md) | The owner's yes to the artifacts | Hard |
| 20 | R3.23 | ~~[Kyant shell scene](20-R3.23-kyant-shell.md)~~ superseded by [Phase 4](../phase4-briefs/README.md) | — | — |
| 21 | R3.24 | ~~[Kyant switch, slider, segmented and tab lens](21-R3.24-kyant-controls.md)~~ superseded by [Phase 4](../phase4-briefs/README.md) | — | — |
| 22 | R3.25 | ~~[Kyant menus, dialogs, sheets, selection bar, notices](22-R3.25-kyant-popups.md)~~ superseded by [Phase 4](../phase4-briefs/README.md) | — | — |
| 23 | R3.26 | ~~[Kyant tuning and retiring the old glass](23-R3.26-kyant-tuning.md)~~ superseded by [Phase 4](../phase4-briefs/README.md) | — | — |

The difficulty column is a guide for how carefully to work. **Hard** steps touch rendering or shared state in ways a test can't fully check. Follow those briefs literally, and stop at their "Stop and ask" points rather than improvising.

## How to work through the steps

Your job is to finish every step in this list, one after another, without waiting to be told to continue.

- **After a step's commit, go straight on to the next step.** Don't stop to summarise, and don't ask whether to continue. Write a short progress note in the step's status file (see rule 9) and move on.
- **Stop only for four reasons:**
  - a "Stop and ask" condition, from this page or from the brief
  - an owner gate (Step 19 asks for the Kyant artifacts)
  - a test that fails for a reason you can't fix within the brief
  - the end of the list

  When you stop, say which step you were on, what is committed, what isn't, and the exact question.
- **A long step is not a reason to stop.** Step 11, for example, is several commits. Commit each group and continue.
- **Never mark a step done** if its tests or the desktop lane didn't pass. Record the failure and stop.

## Where to work

- **Checkout:** `C:\Volume D\Riff\.claude\worktrees\desktop`, branch `desktop/foundation`. Never work in the main checkout `C:\Volume D\Riff`, and don't switch branches.
- **The phone's 0.40.0 code** is on branch `kyant-phase6`. This worktree's `app/` folder is the older 0.30.0 copy, so **don't read the phone code from `app/`**. Read it like this, from the worktree (Git Bash or PowerShell):

```bash
git show kyant-phase6:app/src/main/java/com/musicglass/personal/QueueTime.kt
git grep -n "fun enqueueOutcome" kyant-phase6 -- app/src/main
git show a7d85de          # one phone commit, with its diff
```

  Never `git checkout`, `git merge` or `git cherry-pick` that branch.

- **Shorthand** used in every brief:

| Short form | Path |
|---|---|
| `$D` | `desktop/src/main/kotlin/com/musicglass/desktop` |
| `$T` | `desktop/src/test/kotlin/com/musicglass/desktop` |
| `$DD` | `desktop-data/src/main/kotlin/com/musicglass/data` |
| `$DT` | `desktop-data/src/test/kotlin/com/musicglass/data` |
| `$K` | `kyant-phase6:app/src/main/java/com/musicglass/personal` (phone shared code, read with `git show $K/<File>.kt`; type the full form in commands) |
| `$KT` | `kyant-phase6:app/src/test/java/com/musicglass/personal` (phone unit tests) |
| `$KR` | `kyant-phase6:app/src/main/res/values/strings.xml` (phone strings) |

## Building and testing

Gradle needs the bundled JDK 21. Use **PowerShell** whenever you pass `--tests`; Git Bash breaks the quoting, and an unquoted `*Settings*` expands to `settings.gradle.kts`.

```powershell
$env:JAVA_HOME = "C:\Volume D\Riff\.claude\worktrees\desktop\.toolchain\jdk-21.0.12.1+1"
$env:GRADLE_USER_HOME = "C:\Volume D\Riff\.toolchain\gradle-user-home"
$env:ANDROID_HOME = "C:\Volume D\Riff\.toolchain\sdk"
.\gradlew.bat -PriffDesktop=true :desktop:test --tests "com.musicglass.desktop.QueueOrderTest" --offline --console=plain
```

| Check | Command (after the three variables above) | When |
|---|---|---|
| Compile only | `:desktop:compileKotlin :desktop:compileTestKotlin` | After each batch of edits |
| Focused tests | `:desktop:test --tests "<full class name>"` (repeat `--tests` for several) | Every test class you add or touch, plus the related classes the brief names |
| Offscreen gallery | `:desktop:renderGallery -PriffGalleryOutput=artifacts/desktop/gallery/<step-name>` | Steps that change a screen; then open the PNGs with your image-reading tool and check them |
| Desktop lane | `python scripts/quality/verify.py --lane desktop` (compile, unit, provider-jvm; 15 to 25 minutes, so run it in the background if your tools allow) | Once per step, before its final commit |
| Codec tests | `:desktop:nativeCodecTest` (real FFmpeg, no audio output) | Only if a step touches decoding or `riff_audio.cpp` (none should) |
| Parity register | `python scripts/desktop/parity-register.py --coverage-only` | Step 7, and any step that edits the register |
| Drift report | `python scripts/desktop/drift-report.py` | Step 7 |

Everything runs `--offline`. If Gradle says an artifact is missing offline, stop and report it. Don't go online to fetch it. The single planned exception is Step 19, after the owner's yes.

**Known flaky tests.** These sometimes fail under the full lane's load and pass alone:

- `CollectionGridTest.largeCollectionInventory…`
- `LyricsToolsTest`'s share wait

If one fails, rerun it alone. If it then passes, write "flake, passed alone" in your notes and carry on. Any other failure is real.

**Reading gallery images.** The gallery is drawn by `$T/ui/OffscreenGallery.kt`, and new images are added there. `renderScreen(name, IntSize(w, h), scale) { content }` draws one image headlessly. Look at the existing calls near lines 89–103 and copy their pattern. After rendering, open each new PNG and check the change is visible. A blank or black image is a failure.

## Rules every brief inherits

1. **Screen hold.** Don't launch, show or automate a desktop window. `renderGallery` and tests are headless, so they're allowed. Anything that needs a person looking at the real window goes in `docs/desktop/unfinished-acceptance.md` as an **Owner screen check**.
2. **Listening hold.** No audio through the speakers. Don't run `nativeAudioTest`, `nativeBackgroundTest` or any `*Acceptance` task.
3. **Accounts and secrets.** Never sign in, and never type a password, token or API key. Never write to the owner's YouTube Music, ListenBrainz or Last.fm account. Tests use fakes.
4. **No new hosts or libraries** without the owner. Phase 3 adds none, except the two Kyant artifacts in Step 19, which wait for the owner's yes.
5. **Android stays as it is.** Never edit anything under `app/`, and never touch the `kyant-phase6` branch. Read the phone code, port from it, and copy its test cases into desktop tests.
6. **Port from the phone's shipped code, not its plan.** Where a plan and the `kyant-phase6` code disagree, the code wins, and you correct the plan in the same commit, saying why.
7. **Watched ports go in a pending file.** Every desktop file you port from a phone file gets an entry, but **not** in `docs/desktop/ported-files.json` yet.
   - **Why.** `scripts/desktop/drift-report.py` requires the Android file to exist in this worktree, and it counts changes from `portedFrom` to this branch's `HEAD`. The phone's 0.40.0 files and commits exist only on `kyant-phase6`, so a normal entry would either fail the check or report nothing.
   - **Where.** Add each entry to `docs/desktop/ported-files-pending-0.40.0.json`. Create it in the first step that needs it, with the same shape: `{"version": 1, "entries": [ … ]}`.
   - **The fields:**
     - `desktop`: the repository path
     - `android`: `app/src/main/java/...`
     - `portedFrom`: the **full 40-character** hash of the phone commit you read. For `kyant-phase6` at the time of writing that is `840fe5dfe7e922f7c1800eddc75c2022620f8e4c`; get the current one with `git rev-parse kyant-phase6`.
     - `note`: one sentence
   - **What happens later.** Step 7 explains how the entries move into `ported-files.json` once `kyant-phase6` reaches `main` and `main` is merged here. That merge is an owner action and not part of this run.

   Wherever a brief says "a `ported-files.json` entry", it means an entry in this pending file.
8. **No fake success.** A control that can't do its job is hidden or says why. No invented data on a release path.
9. **Plans stay true.** When a step is done, update these:
   - **The recovery audit:** write "**Done <date>.** …" at the start of the step's row, with what changed and how it was checked.
   - **A status file:** create or extend `docs/desktop/phase3-status.md`, with one section per step. Each section lists the files changed, the tests added, the gallery images, the lane result (suites and tests), and anything held for the owner.
   - **The capability matrix:** update `docs/desktop/capability-matrix.md` if a user-visible capability changed.
   - **Owner checks:** add anything held for the owner to `docs/desktop/unfinished-acceptance.md`.
10. **Commits.** Commit locally on `desktop/foundation` when a step's checks pass.
    - Stage only the files you changed, by name. Never `git add -A`: the worktree has unrelated untracked files.
    - Use a message like `Desktop: queue time left (recovery R3.16)`.
    - End each message with the attribution line your environment requires, if any.
    - Never push.
11. **Code style.** Match the file you are editing.
    - Desktop code is dense, with no spaces around `=` in many files; keep each file's own style.
    - Use the existing helpers: `RiffText`, `RiffColors`, `RiffDesktop` and `RiffSpace` tokens, `riffClickable`, `RiffIcon` and `RiffIcons`.
    - Don't add literal `dp` sizes or alpha values in screens. Use or add a token in the theme files (R3.11 lints this).
    - Keep user-visible strings in the same words as the phone's `strings.xml`, unless a brief says otherwise.

## Stop and ask, in every step

- A brief's file, function or line doesn't exist, or the code is clearly different from what the brief says. Small line drift (within about 20 lines) is normal: find the code by name and carry on.
- A test that passed before your change now fails, and it isn't one of the known flakes.
- The step seems to need a new host, a new library, a window, sound, or an account.
- The phone code and the brief disagree in a way the brief doesn't cover.
- You would need to change more than about 15 files that the brief doesn't name.

## Where product rules come from

- **The phone's code on `kyant-phase6`** is the source of truth for behaviour. Its commit messages explain the owner's choices.
- **The 0.40.0 audit roadmap,** read with `git show kyant-phase6:docs/consolidated-audit-and-implementation-roadmap-2026-11-11.md`. Its task log records the owner's answers of 12 and 13 November (for example 5.7, "NOW PLAYING" removal).
- **Desktop decisions D1 to D23:** the table at the top of `PLAN.md`.
- **The desktop 0.40.0 plan:** [release-0.40.0-plan-2026-11-14.md](../release-0.40.0-plan-2026-11-14.md), Parts 1.1, 1.3 and 1.4.
