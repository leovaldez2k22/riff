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

The owner reported this on 23 December: Home to Radio, Radio to Podcasts and so on. **A fix for the largest freezes is written but not yet measured in the running app** (see "Timed in the running app" below). Two smaller causes were fixed in `3976e7f2`:

- The background fade no longer paints a full-window layer for Radio and Podcasts (a frame of the fade: 15.9 to 9.9 ms).
- Radio's tower lamp stays lit, because its pulse redrew the whole window (57 redraws a second to none).

Whole switches were **not** measurably faster in three alternating runs each. An earlier claim of a clear gain came from one run each and was wrong.

Later the same day, Radio and Podcasts were made cheaper to draw: Radio's side shade is drawn only at the two edges, and the flat bottom of the Podcasts background is a plain rectangle. They look the same. In a side-by-side test, one full drawing went from 15.6 to 11.2 ms for Radio and from 19.0 to 17.3 ms for Podcasts. Whole switches were not timed again.

What is left is the drawing itself. One full drawing now takes this long in a quiet run, and a switch draws two pages at once. A smooth frame has 16 ms in all. Radio and Podcasts are now measured with full pages; earlier figures for them came from almost empty ones and do not compare.

| Radio | Podcasts | Library | Home |
|---|---|---|---|
| 10 ms | 15 to 16 ms | 8 ms | 3 ms |

These numbers come from drawing with the processor. The real app draws with the graphics chip, where big filled areas are cheap, so they may not show where its time goes.

**Timed in the running app (23 December, evening).** The owner clicked between pages with temporary frame timing, on code `b3158ec9`, a 60 Hz screen and the laptop's Intel graphics. The profile was new and signed out.

- **First visits froze.** The first click on each of three pages gave single frames of up to 226, 148 and 71 ms. In them Riff's own work took 5 or 6 ms; the rest was waiting inside the Direct3D flush.
- **Later visits did not.** In nine later page changes the longest frame was 19 to 49 ms, and 30 ms or less in seven of them. That is better, not perfect: a smooth frame is 16 to 17 ms.
- **Reading:** the graphics chip pays for a page's drawing the first time it meets it. Pages built ahead were laid out but never drawn, and the small stand-in drawing (`RiffPageShaderPrimer`) was not enough.

**The fix** (`ui/kit/PageWarmUp.kt`): while Riff is idle, each prepared page is drawn as soon as it is built, beneath the window's black backdrop, half faded and then in full, so nothing of it shows. Pages not visited by then are drawn once more when their feeds and covers have had time to arrive. The wait on the graphics chip moves to that idle moment; it does not disappear, so a short hitch on Home is possible then. A page clicked before its turn still pays on the click.

**A second timed run did not test it.** The first version began drawing only after all pages were built and a further wait. The owner clicked 3 seconds after Riff was ready, before any page had been drawn, and first visits froze as before (up to 258, 105 and 49 ms). That is why each page is now drawn straight after it is built. The seven later page changes in that run were smooth: no frame over 23 ms while a page was moving.

**The third timed run did not reach it either.** The owner's first page click came 1.2 seconds after Riff was ready and the others about a second apart, so the 1.2 seconds without input that the preparation waits for never came: no page was built or drawn ahead. First visits had single frames of 173, 183 and 127 ms, partly building the page (157, 173 and 72 ms of Riff's own work) and partly waiting on the graphics chip (up to about 120 ms a frame). Later visits stayed under 30 ms while a page was moving. So `PageWarmUp` is tested but has **never run before a click in the real app**; preparing pages while idle does not fit how the owner opens Riff.

**Now behind the start-up logo (owner, 23 December: "i agree with preparing behind logo").** Once the workspace has been drawn beneath the finished logo, Library, Podcasts and Radio are built and drawn there, in that order, and only then does the logo fade. They share up to 0.8 s of waiting for the Podcasts and Radio feeds, and the logo waits 3 s for them at most. Settings is still prepared while idle; so was Search until later on 24 December (below). Later covers are drawn once more while idle, for pages not visited yet.

**The logo is slower too (owner, same message: "it happens too fast and finishes too quick").** The wave takes 1.1 s (was 0.48) and the fade 0.32 s (was 0.19): `DESKTOP_WAVE_ARRIVAL_MS` and `DESKTOP_DISSOLVE_MS` in `DesktopStartupLogo.kt`. With the pages, estimated at 0.9 s, the start is expected to be 1 to 2.5 s longer on this laptop. The owner has not yet said whether the speed feels right.

**The fourth timed run showed that drawing the pages was not enough.** It was a cold start (29 s; Riff mostly waited for its files to load from disk after a phone emulator had been running), so the logo reached its 3 s limit with Library drawn, Podcasts just finishing and Radio not built. Library had been drawn ahead and its first visit still waited about 160 ms on the graphics chip.

**Why, and the fix.** The wait was reproduced with no window by replaying Riff's drawing on a new Direct3D context ([page-gpu-2026-12-23.kt.txt](measurements/page-gpu-2026-12-23.kt.txt)). What was left was mostly at the left edge: a page change also moves the sidebar's lens and swaps its icons, and draws the page being left as a layer. Both are now rehearsed beneath the logo as well (`rehearsedSection`, and the page on screen takes its turn first). Worst frame of each first visit, two replays each:

| | Not prepared | Prepared beneath the logo |
|---|---|---|
| Podcasts | 319, 442 ms | 45, 54 ms |
| Radio | 156, 152 ms | 31, 18 ms |
| Library | 129, 98 ms | 62, 26 ms |

Repeated visits stay under about 10 ms. The preparation itself cost the chip 1.0 to 2.0 s in the two replays, so the logo may stay longer than the 0.9 s first estimated, up to its 3 s limit. On a start as slow as the fourth run some pages will still miss their turn.

**The fifth timed run (23 December) used this version.** The wait on the graphics chip was almost gone: opening Podcasts had one frame of 99 ms, 60 of them Riff's own work, then 35 to 40 ms. Radio and Library showed another freeze instead (824 and 1,405 ms): Riff built **Search and Settings** in the background between the press on the sidebar and the page it opened, because a press there counted as use only once the page changed. Since then every press, move and scroll in the workspace counts (`notesInput`), and Search and Settings wait for 4 s without any (was 1.2 s). **That change has not been timed in the running app.**

**The timed copy started far slower than an installed Riff would.** It read thousands of loose class files: 79 % of the UI thread's busy samples in the fifth run were file openings. So its start-up times (23 to 29 s when cold) and the 824 and 1,405 ms above are too high for the installed app. The same likely holds for the first four runs. The next run should use one jar and a class archive (`--prepare-class-archive`), as the installer does. Even so, the first song-player draw (`RiffPlayerGhost`) held Home for 0.4 to 3.6 s just after the logo in these runs and is worth a look.

**The sixth timed run (24 December) was the first realistic one:** one jar and a class archive, a new empty profile, signed out. The timed copy is no longer dominated by loading classes.

- **Start:** Riff was ready 10.3 s after launch (22.6 s in the fifth run). The logo still reached its 3 s limit, with Home and Library drawn. Radio, Search and Settings were built and drawn later, while the mouse rested, before the owner's first page click.
- **First visits:** Podcasts 68 ms and Radio 55 ms in their worst frame. **Library had four long frames in a row (140, 125, 111, 58 ms), nearly all of it waiting on the graphics chip, although it had been drawn ahead.** Later visits: 22 to 25 ms. (A 105 ms gap on the last clicks was first read as a slow frame; Riff had nothing to redraw then.)
- **No collision:** nothing was built or drawn while the owner clicked, so `notesInput` and the 4 s wait did their job in this run.
- **`RiffPlayerGhost`** held Home for about 0.9 s after the logo (0.4 to 3.6 s before). Not changed.

**Found and fixed in that run (tests fail without each fix):**

- **The logo's fade stuttered (254 ms just before it, 211 ms inside it).** The logo had stopped waiting, but the page in hand, Podcasts, was still built and drawn. `RouteHost` now starts nothing once `beneathLogo` is false.
- **What's New stood on top of the start-up logo**, and the owner dismissed it there: it is a popup, which nothing in the window covers. `launchPromptMayShow` waits for the logo to go.
- **Library's covers were drawn ahead too small.** They grow in when the field is built, so the drawing beneath the logo met them before they had arrived. A field built out of sight now starts fully grown. This only matters with a library that has something in it.

**Library's four long frames are not explained.** Replayed with no window, an empty Library takes 5 to 12 ms a frame even on a cold context, and a full one 18 to 19 ms once prepared, so first-time drawing of the page is not the cause there. The frames themselves are needed; see the seventh run.

**The seventh timed run (24 December, packed copy with the three fixes, new empty profile).** Ready 6.6 s after launch. All four pages were built and drawn beneath the logo, its fade had no slow frame (21 ms at most), What's New came after it, and the player's preparation then held Home for about 0.3 s (0.9 s before). The owner's first page click came two minutes later, so this run says nothing about a click right after the start. Worst frame of each first visit: Podcasts 23 ms, Radio 32 ms, **Library 63 ms (39, 63 and 37 ms; the 63 ms is graphics wait)**. Later visits: 20 ms at most. Search was not visited.

In both runs Library was opened from Radio, so the wait may come from Radio leaving rather than from Library. **The frames were not kept:** Riff ends itself as its window closes, before the recorder saved them. Saving them to files does not work either (11 of 16 came back different, with pictures missing). The recorder now replays them itself while Riff shuts down, from memory, and writes `frames/replay.txt` and a picture of each slow frame. This was tested without a window, during a real program exit; its first use on the real app was the eighth run.

**The eighth timed run (24 December) found the cause: the sidebar, not Library.** The replay showed the same three slow frames on the first click on Library (47, 50 and 37 ms), and by tile all of it was in the sidebar. The gliding highlight (`RiffRailLens`) was cut to its shape by a clip on top of its rounded fill; while it glides it is stretched, and the graphics chip had to prepare that clip anew for each kind of outline. The rehearsal beneath the logo only goes to Podcasts, so Library's end of the sidebar was new. The headless test had missed it because it had no mouse and used 100% scaling; at 125% with the same clicks it gives 59, 50, 36 and 37 ms.

**Fixed:** `railLensFill` draws the fill and the light line along the top as one rounded rectangle, without a clip. Headless, the first click on Library is then 4 ms a frame at most, in both repeats. `RailLensLookTest` compares it with the old drawing at four scales: only the soft edge differs, by at most 13 of 255. No test guards the timing, which needs a graphics chip. Confirmed in the real app by the ninth run. In the eighth, Podcasts was 30 ms and Radio 25 ms at worst, later page clicks at most 30 ms except one 53 ms frame on the second visit to Library, which came from the same highlight. Closing What's New had frames of 43 to 48 ms; not looked at (28 ms in the ninth).

**The ninth timed run (24 December) confirmed it.** Ready 6.2 s after launch, smooth logo fade. Worst frame of each first visit: Podcasts 34 ms, Radio 25 ms, **Library 21 ms**; every later visit 20 ms at most. **Search, opened for the first time about 6 s after the logo, had frames of 199 and 57 ms**, nearly all Riff's own work: it had not been built yet (it waits for 4 s without the mouse), and Riff was reading classes from the jar.

**Fixed: the quick-start archive was incomplete.** `--prepare-class-archive` loaded classes one after another for 40 s at most. While the JVM is to write an archive, all 23,055 classes take 94 s that way (6 s without the option), so it stopped after 14,099 to 21,838 of them, and an installed Riff would have had the same gaps. Four threads take 34 s. The real step now gets through 22,262 in its 40 s; only rarely used libraries at the end of the list are left. The step as a whole took 51 s. **Search has not been timed since.** Building it still fell into the click if someone opened it within a few seconds of the start.

**Search is now prepared behind the logo too (owner, 24 December: "Prepare Search too", told that the logo stays about a third of a second longer).** It comes last, after Radio. The logo's limit went from 3 to 3.4 s: in the eighth run it had run out before Radio was drawn. If Search still misses its turn, it keeps the 4 s wait for the mouse (`prebuildIdleMs`). Headless, a first click on Search then costs the graphics chip 16 ms at most. Confirmed by the tenth run.

**The tenth timed run (24 December, all 23,055 classes in the quick-start file).** Search, clicked about 4 s after the logo and still while clicking: **27 ms at worst (199 before)**. First visits: Podcasts 36 ms, Radio 33 ms, Library 21 ms. Later visits 24 ms at most (the gaps of 55 to 126 ms at the end are Riff at rest: no work on either thread). Ready 7.1 s after launch. Search took 0.48 s of the logo's time, more than the third of a second the owner was told, and all pages were done only just within the 3.4 s limit, so on a slower start Search will miss its turn and wait for a 4 s rest instead. The player's preparation held Home for about 0.4 s after the logo.

Next steps:

1. **Time it again in the running app with the fix.** Ask the owner before opening it. Compare first visits with the figures above, read `pages-prepared` and `shell-ready` in the start-up trace for the longer start, and ask the owner whether the logo's speed feels right. Running from source works with the libraries from the unpacked 0.50.0 installer; only the new disc order needs the native build in item 2.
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

- **The tests here were not run with the second command.** They ran through a small runner with no window, sound or internet. Its scripts are on this laptop only, in Claude's memory folder for this project (`desktop-list-scripts/live`, rewritten on 24 December after a restart cleared the temporary folder). The older ones beside it no longer work.
- **Phone sync:** the runner has no network, but the second command does. Do not run the Wi-Fi sync tests that way; phone sync must stay off, or on this computer only.
- **Never run `gradlew --stop`:** it also stops the other session's build.
- **Last results:** 44 focused tests for the page preparation passed on 24 December, 23 focused tests for the quick-start archive passed on 24 December, 77 focused tests around the sidebar passed on 24 December after the highlight fix, 129 the same day (after the three start-up and Library fixes), 97 after background building learned to wait for the mouse, 57 after the Radio and Podcasts drawing change, and 52 on `3976e7f2`. The last full run was on the code of `a41ae2a7`: 2,249 passed, 3 failed.
- **Those three failures:** `RouteHostTest.accountSwitch…` passes alone. `WaveAHostAndSyncTest.fourHundredSyncRecords…` misses its 150 ms limit on a busy laptop. `WifiSyncUiTest.refreshNetworkBinding…` cannot pass without a network.

## Rules from the owner

- **Local only.** Pushing, tagging and publishing each need a clear yes. So does anything that writes to the owner's YouTube Music account.
- **New features are allowed since 25 December 2026**, those of the [revamp report](revamp-report.md) only. Its section 10 says what is built. Until then the rule here was "bug fixes only".
- **Opening the app:** ask every time. The owner does the clicking. No sound without a yes.
- **Closing programs:** close only what you started.
- **Looks:** no glass and no hover glow in the desktop app.
- **Keep:** the parked updater (E6), and Speed dial paging by its two buttons only.
- **Already decided:** dead code is removed, "Sounds like this" is out of the song menu, and the tower lamp stays lit.
- **Signing:** `.toolchain/signing*` is the owner's; do not touch it.
