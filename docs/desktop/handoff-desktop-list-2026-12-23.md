# Handoff: Riff for Windows fix list (23 December 2026)

For whoever continues this work without the earlier conversation. The full record is [the list](smoothness-and-cleanup-plan-2026-12-22.md); its Progress section says what was done and how it was checked. This note says where things stand and what to do next.

## Where it stands

- **Branch:** `fix/desktop-list-1`. Everything is committed. **It exists only on this laptop: nothing is pushed.**
- **Base:** `b9b1b48f`, which is `origin/main`. The local `main` is 7 commits behind that, so compare with `origin/main`.
- **Riff 1.0:** `feature/riff-1.0` (Android, another session, worktree `.claude/worktrees/riff-1.0`) starts from the same commit and touches no desktop files. A trial merge on 23 December had no conflicts. Leave that worktree and its programs alone.
- **Released:** none of it. The latest Riff for Windows is 0.50.0.
- **Outside the desktop app,** this branch changes only `native/riff-audio/riff_audio.cpp` and the phone's lyrics timing (`LyricsModels.kt` and its test).
- **Never seen running:** no fix on this branch has been looked at in the open app.

To continue on another computer, the branch has to get there first. Pushing needs the owner's yes. Without pushing, put it in one file and carry that over:

```powershell
git bundle create riff-desktop-list.bundle origin/main..fix/desktop-list-1
```

There, with `origin/main` fetched: `git fetch <path>\riff-desktop-list.bundle fix/desktop-list-1:fix/desktop-list-1`.

## What is open, in suggested order

### 1. Lag when switching between the main pages

The owner reported this on 23 December: Home to Radio, Radio to Podcasts and so on. **It is not solved.** Two causes were fixed in `3976e7f2`:

- The background fade no longer paints a full-window layer for Radio and Podcasts (a frame of the fade: 15.9 to 9.9 ms).
- Radio's tower lamp stays lit, because its pulse redrew the whole window (57 redraws a second to none).

Whole switches were **not** measurably faster in three alternating runs each. An earlier claim of a clear gain came from one run each and was wrong.

Later the same day, Radio and Podcasts were made cheaper to draw: Radio's side shade is drawn only at the two edges, and the flat bottom of the Podcasts background is a plain rectangle. They look the same. In a side-by-side test, one full drawing went from 15.6 to 11.2 ms for Radio and from 19.0 to 17.3 ms for Podcasts. Whole switches were not timed again.

What is left is the drawing itself. One full drawing now takes this long in a quiet run, and a switch draws two pages at once. A smooth frame has 16 ms in all. Radio and Podcasts are now measured with full pages; earlier figures for them came from almost empty ones and do not compare.

| Radio | Podcasts | Library | Home |
|---|---|---|---|
| 10 ms | 15 to 16 ms | 8 ms | 3 ms |

These numbers come from drawing with the processor. The real app draws with the graphics chip, where big filled areas are cheap, so they may not show where its time goes.

Next steps:

1. **Time it in the running app.** The owner was asked on 23 December and said "not now". Ask again before opening it. The app has no frame timing built in, so add some for development only. Running from source needs the native build in item 2.
2. **Then decide what else to make cheaper.** The shadows, curtains, brick lines and second wall fill were measured and cost 0.3 to 1.5 ms each, so they were left alone. The largest parts left are the Podcasts background and front picture and the Radio sky, which are all visible. Library has not been looked at.

To repeat the measurement, use [page-cost-2026-12-23.kt.txt](measurements/page-cost-2026-12-23.kt.txt); its first lines say how. Alternate old and new code and run each several times: the laptop is usually busy, and single runs differ by more than most fixes.

### 2. Disc numbers need a new `riff_audio.dll`

Local albums play disc by disc since `a41ae2a7`, but only once the audio library passes on the disc tag. That change (`decoderTags` in `native/riff-audio/riff_audio.cpp`) **has never been compiled or run.** With the old library, albums keep their current order.

`.toolchain/desktop-native` is missing here. It needs:

- **Zig 0.15.2**, a 93 MB download pinned in `native/riff-audio/dependencies.json`.
- **The audio-only FFmpeg package**, built by `scripts/desktop/build-ffmpeg-audio-only.sh` on Linux.

Then run `python scripts/desktop/build-phase1-native.py`. The GitHub workflow "Desktop Package MSI" (`.github/workflows/desktop-package.yml`) does all of this and makes an installer too, but it needs the branch pushed. Either way, ask the owner first.

Afterwards, scan a two-disc album and check the order.

### 3. Smaller items

- **E4, leftover glass:** first check whether the glass settings on screen still change anything. The owner wants no glass in the desktop app.
- **E7, tidying:** duplicate design-number files, test-only code in shipped screens, tests for removed code, very large files, one out-of-date document.
- **F, guards:** F1 to F10 in the list, partly covered by the tests added so far.

### 4. Later, at the owner's word

- **Full desktop test run.** Owner, 23 December: "dont run full desktop tests yet, we will do that later, after all features are finalized, do focused tests for now."
- **Installer test.** Installing and updating with a real new installer, including its new last step (`--prepare-class-archive`). The owner said it is not urgent.

## Building and testing

Use the JDK and Gradle home in `.toolchain`, and set `ANDROID_HOME` to `.toolchain/sdk`. The build needs about 4 GB of free memory; the last one took 4.5 minutes, and a clean one up to 17.

```powershell
.\gradlew.bat --offline -PriffDesktop=true :desktop:testClasses
```

```powershell
.\gradlew.bat --offline -PriffDesktop=true :desktop:test --tests "com.musicglass.desktop.RadioStageTest"
```

- **The tests here were not run with the second command.** They ran through a small runner with no window, sound or internet. Its scripts are on this laptop only, in Claude's memory folder for this project (`desktop-list-scripts`), and they rely on a temporary folder that may be gone.
- **Phone sync:** the runner has no network, but the second command does. Do not run the Wi-Fi sync tests that way; phone sync must stay off, or on this computer only.
- **Never run `gradlew --stop`:** it also stops the other session's build.
- **Last results:** 57 focused tests passed after the Radio and Podcasts drawing change, and 52 on `3976e7f2`. The last full run was on the code of `a41ae2a7`: 2,249 passed, 3 failed.
- **Those three failures:** `RouteHostTest.accountSwitch…` passes alone. `WaveAHostAndSyncTest.fourHundredSyncRecords…` misses its 150 ms limit on a busy laptop. `WifiSyncUiTest.refreshNetworkBinding…` cannot pass without a network.

## Rules from the owner

- **Local only.** Pushing, tagging and publishing each need a clear yes. So does anything that writes to the owner's YouTube Music account.
- **Bug fixes only.** The bugs in this list are open work; new Windows features are not.
- **Opening the app:** ask every time. The owner does the clicking. No sound without a yes.
- **Closing programs:** close only what you started.
- **Looks:** no glass and no hover glow in the desktop app.
- **Keep:** the parked updater (E6), and Speed dial paging by its two buttons only.
- **Already decided:** dead code is removed, "Sounds like this" is out of the song menu, and the tower lamp stays lit.
- **Signing:** `.toolchain/signing*` is the owner's; do not touch it.
