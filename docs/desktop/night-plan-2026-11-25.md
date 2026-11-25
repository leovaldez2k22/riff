# Desktop solo night — 25–26 November 2026

The owner gave the night of 25 November to "run all the tests that need only you". Branch `desktop/foundation`, worktree `C:\Volume D\Riff\.claude\worktrees\desktop`, from `ab30887d` (Windows 10 support, D40). The desktop lane passed (`PASS_LOCAL`) before the night began.

Runner: `artifacts/desktop/night-2026-11-25/night.sh` (not committed; `artifacts/` is ignored). It runs each step alone and appends start, end, exit code and duration to `summary.txt`. Each step's log and test XML land next to it. `bash night.sh N` resumes from step N.

## Before the owner goes to bed

- **Mute the laptop or turn it down low.** Steps 7–9 play audio through the default output (WASAPI). Muting does not stop the tests.
- Leave the laptop on mains power, with sleep off. Claude asks the app to keep it awake.
- If the phone's API 30/31/33 emulator runs also happen tonight, say which comes first. Timing steps (1–6, 10) must not share the machine with an emulator; the rest can.

## Steps (runner order)

| # | Step | Why it is outside the lane | Pass |
|---|---|---|---|
| 1 | `:desktop:preparedNextTimingTest` | 100 ms prepared-Next wall-clock budget | all pass |
| 2 | `:desktop:lyricsSearchTimingTest` | 10k-song warm query timing | all pass |
| 3 | `:desktop:largeLibraryTimingTest` | 50k-row query limit | all pass |
| 4 | `:desktop-data:fullTextTimingTest` | 10 ms warm full-text p95 (moved out 25 Nov) | all pass |
| 5 | `:desktop-data:encoreLoadAcceptance` | timed 100k-play load | all pass |
| 6 | `:desktop-data:libraryTableLoadAcceptance` | timed 100k-row paging | all pass |
| 7 | `:desktop:nativeBackgroundTest` | native audio and corpus. On 25 Nov two of 26 failed on WASAPI producer-stall timing in a loaded lane; recheck alone | all pass, or each failure explained |
| 8 | `:desktop:nativeCodecTest` | codec corpus | all pass |
| 9 | `:desktop:automixRecordedTest` | recorded Automix corpus | all pass |
| 10 | `:desktop:probeDesktopStartup` (5 runs) | startup plan Phase 6: cold, mid-session (look-ahead) and replay, on the real network, signed out | numbers logged in the startup plan |
| 11 | `:desktop:packageRiffMsi` | release image and MSI. **Build only, never install** | MSI built |
| 12 | `audit-phase1-package.py` | imports and runtime inventory of the image | passes; `sbom.md` inventory refreshed if it changed |
| 13 | `verify.py --lane desktop` | the final full lane, last, after any fix the night needed | `PASS_LOCAL` |

## Code work while steps run (no source edits while step 13 runs)

1. **Startup Phase 6, the remaining cases:** extend `DesktopStartupTimingProbe` with partly cached (`cache_start` and lease renewal), skip with a look-ahead hit, offline replay of a cached song, and a 60 s play with seeks and a crossfade. Same rules: one public song, signed out, isolated folder, no URLs or titles in logs. Record the results in the startup plan's log.
2. Any failure from steps 1–12 gets a fix with a regression test, or a written reason it is environmental, and reruns alone.
3. Windows 10: nothing can run on Windows 10 here (Windows 11 Home, no Hyper-V or Sandbox). Read-only checks only: confirm that every native import the package audit lists exists on Windows 10 22H2 (`api-ms-win-*` sets included). Record the result in `release-checklist.md`.

## Holds (unchanged)

No pushes, publishing or PRs. No sign-in, credentials, or writes to YouTube Music, ListenBrainz or Last.fm. No MSI install. Nothing in `app/` or the phone checkout. No `gradlew --stop`, no broad process kills, never port 8765, one Gradle build at a time with two workers, and no new library or network host.

## Morning

Write [the night report](night-report-2026-11-25.md) (written 26 November, 03:15): each step's result, fixes and their commits, the startup numbers, and what is still the owner's. That covers the 13.11 signed-in check, the Wi-Fi sync cross-device checks, the loopback and stems listens, the 5B screen approval, a Windows 10 22H2 install, and Release Tasks 11.1–11.9 (signing, hosts). NVDA ships untested (D38, D40).
