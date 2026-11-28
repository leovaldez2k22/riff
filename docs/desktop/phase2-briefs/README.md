# Phase 2 task briefs (recovery R2)

Written 11 November 2026, against `desktop/foundation` at `6b531f8`. One brief per task of Phase 2 in [the recovery audit](../recovery-audit-2026-11-11.md), numbered in the order they should be done. Each brief is meant to be handed to a model on its own, together with this page.

**Read this page first, every time.** It holds the rules every brief relies on and doesn't repeat.

## Order

| Step | Task | Brief | Waits for | Model |
|---|---|---|---|---|
| **A. Groundwork** |||||
| 1 | R2.11 | [Source drift report](01-R2.11-drift-report.md) | — | Smaller |
| 2 | R2.1 | [Sign-in spike (D7)](02-R2.1-sign-in-spike.md) | Ends waiting for the owner's D7 decision | Stronger |
| **B. While D7 is open** |||||
| 3 | R2.8 | [Import an Android backup](03-R2.8-backup-import.md) | — | Smaller |
| 4 | R2.9 | [Export](04-R2.9-backup-export.md) | Step 3 | Smaller |
| 5 | R2.10 | [Close the audio and lyrics register rows](05-R2.10-register-rows.md) | — | Stronger |
| 6 | R2.12 | [Select several songs](06-R2.12-select-several.md) | — | Stronger |
| 7 | R2.13 | [Never play](07-R2.13-never-play.md) | Step 6 | Smaller |
| 8 | R2.24 | [About this song (song and artist background)](08-R2.24-about-this-song.md) | — | Smaller |
| 9 | R2.14 | [Lyric translations and source choice](09-R2.14-lyric-translations.md) | — | Stronger |
| 10 | R2.16 | [Search by lyrics](10-R2.16-search-by-lyrics.md) | Step 9 | Stronger |
| 11 | R2.15 | [song.link and most-replayed jump](11-R2.15-songlink-most-replayed.md) | — | Smaller |
| 12 | R2.18 | [Playlist import](12-R2.18-playlist-import.md) | Step 6 | Smaller |
| 13 | R2.17 | [Scrobbling](13-R2.17-scrobbling.md) | — | Smaller |
| 14 | R2.19 | [AutoEq headphone profiles](14-R2.19-autoeq.md) | — | Smaller |
| **C. After the owner decides D7** |||||
| 15 | R2.2 | [Session store](15-R2.2-session-store.md) | D7 | Stronger |
| 16 | R2.3 | [Account screen and entry points](16-R2.3-account-screen.md) | Step 15 | Smaller |
| 17 | R2.4 | [Signed-in Home and Podcasts](17-R2.4-signed-in-home.md) | Step 15 | Smaller |
| 18 | R2.5 | [Read-only account library](18-R2.5-account-library.md) | Step 15 | Smaller |
| 19 | R2.6 | [Signed-in stream access](19-R2.6-signed-in-streams.md) | Step 15 | Stronger |
| 20 | R2.7 | [Account writes](20-R2.7-account-writes.md) | Step 18 and the owner's D8 decision | Stronger |
| **D. No listening needed** |||||
| 21 | R2.23 | [Mixes from Encore](21-R2.23-encore-mixes.md) | Step 7 | Smaller |
| 22 | R2.26 | [M4A export](22-R2.26-m4a-export.md) | — | Smaller |
| 23 | R2.28 | [Blend by QR](23-R2.28-blend-qr.md) | Steps 7 and 12 | Smaller |
| 24 | R2.25 | [DJ order](24-R2.25-dj-order.md) | — | Stronger |
| **E. After the owner's listening session (R1.13)** |||||
| 25 | R2.21 | [Pause on mute, resume on reconnect](25-R2.21-pause-on-mute.md) | R1.13 | Stronger |
| 26 | R2.20 | [Pitch (Key)](26-R2.20-pitch.md) | R1.13 | Stronger |
| 27 | R2.22 | [Visualizer](27-R2.22-visualizer.md) | R1.13 | Stronger |
| 28 | R2.27 | [Sing](28-R2.27-sing.md) | Step 24 and R1.13 | Stronger |

"Smaller" means a smaller model can do it with this brief. "Stronger" means it needs judgment the brief can't fully write down: design choices, native code, or work that is only right when someone listens to it. If a smaller model hits a "Stop and ask" condition, hand the task up instead of guessing.

If D7 is still open when Stage B ends, go on with Stage D. If R1.13 still hasn't happened when Stage D ends, Stage E waits. **Step 25 exception (owner, 14 November 2026):** headless implementation/tests may precede R1.13; its real screen/sound/headset/mixer checks remain held. This did not waive Steps 26–28's start prerequisite. **Step 26 exception (owner, 14 November 2026):** after Step 25 is committed, Step 26 may also be implemented/tested headlessly before R1.13. Shifted-blend listening, native endpoint and real screen acceptance remain held. Steps 27–28 still wait for R1.13 unless separately authorized. **Subsequent owner authorization, 14 November:** continue the remaining steps headlessly while R1.13 stays on hold. Steps 27 and 28 may therefore be implemented/tested before that session; screen, speaker and hardware acceptance remain held. Step 28 owner chose bundling the existing verified Android model; the owner subsequently chose preparation ahead after the full-song measurement (recorded in sing-status.md).

## Where to work

- **Checkout:** `C:\Volume D\Riff\.claude\worktrees\desktop`, branch `desktop/foundation`. Never work in the main checkout `C:\Volume D\Riff`, and don't switch branches.
- **Shorthand** used in every brief (same as `PLAN.md`):

| Short form | Path |
|---|---|
| `$D` | `desktop/src/main/kotlin/com/musicglass/desktop` |
| `$T` | `desktop/src/test/kotlin/com/musicglass/desktop` |
| `$DD` | `desktop-data/src/main/kotlin/com/musicglass/data` |
| `$DT` | `desktop-data/src/test/kotlin/com/musicglass/data` |
| `$SQ` | `desktop-data/src/main/sqldelight/com/musicglass/data` (`Library.sq` plus migrations `1.sqm` to `15.sqm` (schema 16 after R2.31; schema 15 after R2.30); a schema change adds the next `.sqm`) |
| `$A` | `app/src/main/java/com/musicglass/personal` (Android, shared code) |
| `$AP` | `app/src/plus/java/com/musicglass/personal` (Android, Riff+ only) |
| `$AT` | `app/src/test/java/com/musicglass/personal` (Android unit tests) |
| `$APT` | `app/src/testPlus/java/com/musicglass/personal` (Android Riff+ unit tests) |

## Building and testing

Gradle needs the bundled JDK 21; the system JDK 20 won't build desktop. In **PowerShell** (use PowerShell whenever you pass `--tests`, since Git Bash mangles the quoting):

```powershell
$env:JAVA_HOME = "C:\Volume D\Riff\.claude\worktrees\desktop\.toolchain\jdk-21.0.12.1+1"
$env:GRADLE_USER_HOME = "C:\Volume D\Riff\.toolchain\gradle-user-home"
$env:ANDROID_HOME = "C:\Volume D\Riff\.toolchain\sdk"
.\gradlew.bat -PriffDesktop=true :desktop:test --tests "com.musicglass.desktop.QueuePlannerTest" --offline --console=plain
```

| Check | Command (after the three variables above) | When |
|---|---|---|
| Focused tests | `:desktop:test --tests "<class>"` or `:desktop-data:test --tests "<class>"` | While working, for every class you touch |
| Prepared Next timing | `:desktop:preparedNextTimingTest` | PLAN 2.8 100 ms memory-output benchmark; run alone, separate from the loaded lane |
| Compile only | `:desktop:compileKotlin :desktop:compileTestKotlin` | After each edit batch |
| Desktop lane | `python scripts/quality/verify.py --lane desktop` (compile, unit, provider-jvm; about 15 minutes) | Once before calling a task done |
| Codec tests | `:desktop:nativeCodecTest` (real FFmpeg, no audio output) | Tasks that touch `riff_audio.cpp` or decoding |
| Offscreen gallery | `:desktop:renderGallery -PriffGalleryOutput=<dir>` (headless, no window) | Tasks that change a screen |
| Parity register | `python scripts/desktop/parity-register.py --coverage-only` | Tasks that close a register row |

Everything runs `--offline`. If Gradle says an artifact is missing offline, stop and report it; don't go online to fetch it, since a new dependency needs the owner (rule 4 below).

**Known flaky tests.** These fail now and then under the full lane's load and pass alone. If one fails, rerun it alone; if it passes alone, record it as a flake in your notes and carry on. Any other failure is real.

- `CollectionGridTest.largeCollectionInventory…` (Compose `IllegalArgumentException`)
- `LyricsToolsTest`'s share wait (bounded by 20 s of wall time since R1.2)

**Resolved 14 November 2026:** `NativeAudioIntegrationTest.realCompressedGaplessQueueHasExactlyTheDecodedFramesAndNoInsertedPcm` previously mistook temporary final-track buffering for queue completion. Its latch now waits for a non-buffering stop; strict frame/PCM assertions remain unchanged. Corrected isolated, full native and fresh-repeat runs pass. This case no longer has a flaky-test exception. [Diagnosis and receipts](../bluetooth-speaker-seek-status.md).

## Rules every brief inherits

1. **Screen hold.** Don't launch, activate or automate a desktop window. Tests run headless, and `renderGallery` draws offscreen; those are allowed. Anything that needs a person looking at the real window goes on the owner's list as **Owner screen check**, not done.
2. **Listening hold.** Don't play audio through the speakers. `nativeCodecTest` and tests that only decode are fine. `nativeAudioTest`, `nativeBackgroundTest` and any `*Acceptance` task that opens a WASAPI endpoint need the owner's go; until then, list them as pending in your notes.
3. **The owner's account and passwords.** Never sign in, never type a password, token or API key anywhere, and never write to the owner's YouTube Music, ListenBrainz or Last.fm account. Tests use fakes. Real-account checks are for the owner.
4. **New network hosts and libraries.** A host Android already uses for the same feature, with the same fields and trigger, counts as approved for desktop (decision D14), but you still add it to `docs/privacy.md` and `docs/desktop/sbom.md`. A host or library Android doesn't use needs the owner first. Pin and verify every new artifact.
5. **Android stays as it is.** Never edit anything under `app/`. Read it, port from it, and copy its test cases into desktop tests.
6. **Port from Android's shipped code, not its plan.** Where `PLAN.md` and the Android code disagree, the code wins, and you correct `PLAN.md` in the same change, saying why. Each brief lists the disagreements already known.
7. **Watched ports.** After step 1 exists, every desktop file you port from an Android file gets an entry in `docs/desktop/ported-files.json` (Android path, desktop path, the Android commit you read).
8. **No fake success.** A control that can't do its job is hidden or says so. No fixture data, invented IDs or synthetic audio on a release path.
9. **Plans stay true.** When a task is done: tick its box in `PLAN.md` with a dated "Done" note (what changed, how it was checked, what is still open); mark the row in the recovery audit; update `docs/desktop/parity-register.md` rows it closes and `docs/desktop/capability-matrix.md` if a capability changed; add anything held for the owner to `docs/desktop/unfinished-acceptance.md`.
10. **Commits.** Commit locally on `desktop/foundation` when a task's checks pass, staging only the files you changed, with a message like `Desktop: never play (PLAN 12.7, recovery R2.13)`. Never push.

## Stop and ask, in every task

- A brief's file or class doesn't exist, or the code is clearly different from what the brief says.
- A test that passed before your change fails, and isn't one of the known flakes.
- The task seems to need a new host, a new library, a window, sound, or an account.
- `PLAN.md`, the audit and Android's code disagree in a way the brief doesn't cover.

## Where product rules come from

- Android's answers Q1 to Q25: section 3 of `docs/feature-implementation-plan-0.30.0-2026-11-07.md`. They were proposals; **the owner's actual answers are in that file's implementation log (section 7)**, and several differ (each brief names them).
- Desktop decisions D1 to D16: the table at the top of `PLAN.md`.
- The feature's design: section 4 of the 0.30.0 plan, under the feature's number.

## After the numbered briefs

Owner started **R2.29 / PLAN 7.11** headlessly on 14 November 2026, after Steps 27–28 were committed. Its scope/Done when is in PLAN.md and its receipts/file ledger are in [all-silence status](../all-silence-status.md). This is the named audit follow-up, not an instruction to start R2.30/R2.31. Screen/listening/account/native gates above remain in force.

Owner started **R2.30 / PLAN 7.12** headlessly on 14 November 2026 after R2.29. No numbered brief exists beyond Step 28; PLAN 7.12 and the R2.10 integration ledger define this task. The owner approved its metadata-only native extension. R2.30 is complete headlessly: 359 focused cases, 13 decode-only codec tests, two real sparse probes and final desktop lane PASS_LOCAL (1,147 tests / 229 suites, zero failures/skips). Implementation, receipts and local commit are recorded in [transition status](../transition-integration-status.md) and [exact proposal](../transition-native-metadata-proposal.md). This does not authorize R2.31/Phase 3 or lift R1.13/window/speaker/account holds.

Owner started **R2.31 / PLAN 8.8** headlessly on 15 November 2026. No numbered brief exists beyond Step 28; PLAN 8.8 and the R2.10 source ledger define this follow-up. [Downloaded-lyrics status](../downloaded-lyrics-status.md) records behavior, Android source corrections, schema 16, bounds and focused/desktop receipts. Owner screen/listening/account/device checks are deferred until after Phase 3 implementation/headless completion, as requested; this does not mark them passed or authorize starting Phase 3 in this task.
