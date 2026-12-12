# Desktop performance profile, 11 December 2026

Measured on branch `desktop/redesign-v2-impl` (after be519248) on the owner's laptop (12 logical CPUs, Iris Xe). Phone
sessions were still building in the background, so wall-clock times are noisy; the figures below are counts and CPU
shares, which that load affects far less.

How to repeat:

- Rebuild counts: `:desktop:test --tests "com.musicglass.desktop.StateFanOutMeasurement"`; the report is written to
  `desktop/build/fanout-report.txt`. No window opens.
- Start-up profile: `:desktop:run -PriffJfr=<file.jfr>`, then `jfr print --json --events jdk.ExecutionSample <file.jfr>`.

## 1. One state change rebuilds the whole frame around the page

All app state is one `HostSnapshot` (205 fields, ~400 write sites). The test changes fields that the open page does not
show and counts every composable that runs, using Compose's own trace hooks:

| Open page | Composables rerun per unrelated change |
|---|---|
| Home | 189 |
| Library | 202 |
| Settings | 492 (the whole Settings page) |

The same set reruns whatever field changes: the workspace, sidebar rail and its tabs, search button, route host, page
frame and glass surfaces. Home's own shelves are skipped. The window's distinct check (copy + compare of all fields) costs
2–9 µs per emission, which is small. The per-change cost is a few milliseconds of UI-thread CPU; it adds up when many
changes land in a burst, as at start-up.

## 2. Before the window is ready (0–6 s): the Java cold start

Shell ready at 5.9 s in this run. By then the JVM had loaded about 11,000 classes and the JIT had compiled about 5,700
methods (8.1 s of compiler-thread time). The JVM used 5–20 % of the machine, roughly one core. Few CPU samples land in
Riff's own code. This is the Java/Compose floor; rewriting Riff's code barely changes it. Options that do:
JDK 25's ahead-of-time cache (JEP 483/515; the toolchain is JDK 21.0.12), the packaged class-data archive skipped on
11 December, and loading fewer classes before the first frame.

## 3. After the window is ready (6–16 s): the machine is saturated

The JVM used 43–61 % of all 12 threads (machine total 94–99 %) for about 8 s. 581 CPU samples in that window:

| Where | Share |
|---|---|
| Cover pictures: `withoutLetterbox` reading pixels through `BufferedImage.getRGB` (`ComponentColorModel` per pixel) and decode | ~31 % |
| YouTube JSON parsing (`catalogRenderer`, `parseCatalogCards`, home sections) | ~12 % |
| `RiffScreenWarmup` thread | ~8 % |
| Compose (UI thread) | ~10 % |

Garbage collection: 91 collections and 593 ms of pauses in the 37 s run, heap up to 528 MB of the 768 MB cap. The
per-pixel `getRGB` path allocates for each pixel, so it is the likely main source.

Player warm-up logged 7.8 s and album warm-up 3.2 s in the same run.

## What this means

- The felt lag after opening is mostly two hot spots (cover letterbox check, JSON parsing) and the warm-up, not the
  screens' structure. They can be fixed in place.
- The single-snapshot state is a real structural cost (section 1) and the cause of the recurring "change here, lag there"
  fixes, but it is not the largest measured cost today.
- The time before the window appears is mostly the Java cold start; only a runtime-level change moves it.

## After the cover-pixel fix (same day)

Covers are now read straight from an INT_RGB copy's array (`opaquePixels`, `withoutLetterboxPixels`) instead of through
`getRGB`. In the ~10 s after the window was ready, the artwork pixel code fell from about 150 of 581 CPU samples (26 %)
to about 9 of 230 (4 %). The laptop was at 100 % CPU from the phone sessions during the second run, so wall-clock
start-up (12.8 s there against 5.9 s) and the JVM's CPU share cannot be compared between the runs.

Garbage collection did not change (94 collections, 687 ms of pauses in 42 s), so most of the garbage comes from
elsewhere. The next largest costs are now YouTube JSON parsing (`catalogRenderer`, `parseCatalogCards`, `HashMap`
lookups) and the `RiffScreenWarmup` thread.

## After the renderer index (same day)

`catalogRenderer` searched the whole response for each renderer a parse asks for, and most of them are absent. The
second question about the same large tree (2,000+ nodes searched) now builds an index of every key's first match in one
walk; `CatalogRendererIndexTest` checks the index gives exactly the search's answer. In the ten seconds after the window
was ready, parser frames went from 56 of 227 CPU samples (25 %) to 43 of 288 (15 %); what remains is mostly
`parseCatalogCards`' own walk and building the index. The laptop was again busy (48 % CPU from the phone sessions), so
wall-clock start-up is not compared. Garbage collection again did not change (96 collections, 738 ms in 43 s): the
remaining garbage is most likely the JSON trees themselves and Compose, not these searches.

## After trimming the warm-up (same day)

The warm-up's drawing now waits until Riff's own CPU use is under 10 % of the machine for three half-second checks
(30 s at most), and draws 1 player frame instead of 4 and 12 album frames instead of 40. Feeds are still asked for at
once. Measured launch: shell ready 8.0 s; the drawing waited 10.5 s for quiet, then the player took 0.3 s (was
7.8-11.4 s) and the album 1.1 s (was 3.2-7.2 s). Garbage collection fell from 96 collections (738 ms) in 43 s to 80
(587 ms) in 51 s.

Riff's CPU share in the 12 s after the window opened barely changed (34 % to 32 % of the machine): the warm-up was not
what kept it busy. What does is the JIT compiler (52 s of compiler-thread time over the run) and parsing the feeds on the
worker threads. Only a runtime that keeps compiled code between launches (JDK 25's ahead-of-time cache) removes the
compiler's share.

## First visits and the start-up path (evening, 11 December 2026)

Two pasted audits asked why a page's first visit freezes and a second does not, and where start-up time goes. Everything
below was measured without opening a window: `NavigationFirstVisitMeasurement` and `StartupPathMeasurement` (both in
`desktop/src/test`, run on demand), the 14:31 real-window recording (`start5.jfr`) read again, and two JDK 21 experiments.
Other sessions kept the laptop at 70-77 % CPU throughout, so read the absolute numbers as loaded-machine numbers; each
comparison is inside one run.

How to repeat (each is a fresh JVM; reports in `desktop/build/`):

- `:desktop:test -PriffDesktop=true -PriffBench=cold --tests "com.musicglass.desktop.NavigationFirstVisitMeasurement"` (`nav-bench-cold.txt`)
- the same with `-PriffBench=warm`: the page warm-up runs first (`nav-bench-warm.txt`)
- `:desktop:test -PriffDesktop=true -PriffBench=startup -PriffBenchProfile=<data folder> --tests "com.musicglass.desktop.StartupPathMeasurement"`
  (`startup-bench.txt`; copies only `settings.json`, `session.sqlite` and `library/library.sqlite`, never account files)
- a real launch now prints `RIFF_STARTUP_TRACE` with the shell-ready line: each phase in ms since the JVM started
  (`main instance bootstrap host app host-joined window-frame actor-settings audio-handshake library initialized
  shell-composed home-feed wave dissolve overlay-done shell-ready`); `-Driff.startupTrace=true` prints each as it happens.

### Why the first visit freezes and the second does not

The workspace is composed off screen as `main()` feeds it (1440 x 900, the player host included), Home is shown for 11 s
so the kept sections are built, then each page is opened with the rail's or a card's command and 30 frames are drawn
through its transition; then the same again. Worst frame of the visit:

| Page | Visit 1 | Visit 2 | Visit 1 after the warm-up | Composables (both visits) | Classes loaded on visit 1 | Class loading on the UI thread, visit 1 |
|---|---|---|---|---|---|---|
| Settings | 952 ms | 254 ms | 186 ms | 4,188 | 315 | 323 ms |
| Search | 673 | 539* | 92 | 2,449 | 953 | 553 |
| ThisPc | 335 | 112 | 166 | 3,171 | 119 | 69 |
| WifiSync | 285 | 115 | 148 | 2,639 | 279 | 133 |
| Diagnostics | 199 | 112 | 98 | 2,139 | 35 | 29 |
| Charts | 171 | 81 | 146 | 2,375 | 69 | 46 |
| Encore | 149 | 42 | 60 | 1,369 | 139 | 66 |
| Downloads | 143 | 80 | 75 | 1,536 | 57 | 51 |
| History | 104 | 69 | 55 | 2,174 | 66 | 38 |
| Account | 74 | 30 | 41 | 1,954 | 26 | 15 |
| Podcasts, Radio, Library (kept) | 85-110 | 51-58 | 64-160 | 2,700-3,500 | 5-11 on the UI thread | 10-17 |

\* Search's second visit drew more (3,513 composables: its moods and recent searches had arrived).

An earlier run of the same measurement without the player host gave the same picture (Album 838 against 188 ms, ThisPc
743 against 155, Settings 615 against 207, Search 577 against 172). Sum of the visits' worst frames: 4,219 ms on visit 1,
2,135 ms on visit 2, 2,118 ms on visit 1 after the warm-up; class loading on the UI thread during the visits: 1,667 ms,
13 ms, 483 ms (what is left is Album and the full player, which the measurement does not warm; the app warms both).

What this shows:

- **The tree is not the cause.** A page that is not kept is composed from nothing on every visit, and both visits compose
  exactly the same number of composables. Settings' 4,188 took 611 ms to compose the first time and 89 ms the second.
- **The cause is cold code.** On the first visit the page's classes are loaded and verified on the UI thread (up to
  0.55 s, Search: 953 classes) and its code runs in the interpreter until the JIT has compiled it (1-2 s of compiler time
  per heavy page, on other threads, competing for the processor). The second visit finds the classes loaded and the hot
  code compiled.
- **The kept sections have no first-visit cost:** they are built a few seconds after start (`KEEP_PREBUILD_DELAY_MS`).
  Measuring hidden kept pages costs nothing while the window keeps its size: Compose skips a page whose constraints are
  unchanged and that nothing invalidated. A window resize measures all of them, which the visits above do not include.
- **The old warm-up could not help.** It drew only the full player (1 frame) and an album page, and it gave up entirely
  as soon as the listener opened any page before the processor went quiet (5-20 s after start in the logs), which is
  exactly when people click around.
- **GPU work cannot be seen off screen.** Skia here draws on the processor, so Direct3D pipeline and shader compiles are
  not in these numbers. Liquid glass is being removed from the Windows app (owner, 10 December), which removes the
  runtime shaders the old audit suspected; a `-PriffJfr` run of the real window measures the rest.

Fix (this change): once the app is quiet, `warmPages` (ScreenWarmup.kt) draws the ten pages that are not kept (Search,
Settings, ThisPc, Wi-Fi sync, Charts, Encore, Downloads, History, Account, Diagnostics) off screen in the real
`DesktopWorkspace`, three frames each, one page held at a time, on the warm-up's low-priority thread (6.1 s of
background work off screen in the test, 0.3-1.2 s per page). Every command those off-screen pages send is dropped
(`ScreenWarmupGate`, checked in `DesktopHost.dispatch`, carried to other threads with the warm-up's coroutines), so the
warm-up cannot navigate, load or change anything. Navigating no longer cancels the warm-up.

### Start-up: what blocks the window and what follows it

Headless cold path (`StartupPathMeasurement`, the owner's 49 MB library copied, three runs):

| Step | Time | Classes |
|---|---|---|
| `readDesktopBootstrap` (overlaps the instance wait) | 305-458 ms | 306 |
| `DesktopHost(...)` constructor (the window's composition waits for it at `hostLoad.join()`) | 0.9-1.4 s | ~700 |
| its actor until `initialized` (settings, audio handshake, library database: 0.7 s of it) | 1.6-1.9 s | ~1,100 |
| the rest of the actor's start-up wiring | 0.84-0.86 s | ~500 |
| Home's first workspace frame off screen (scene set-up, then the frame) | 2.7-3.5 s + 2.3-3.2 s | ~3,800 |

The constructor's time is class loading (578 class loads inside it) and building the 205-field `HostSnapshot`; no single
Riff call stands out. In the real 14:31 launch (dev run, which maps the class archive) the host thread ran from 1.70 to
1.96 s and the UI thread started at 1.91 s, so **the window waited at most about 50 ms for the host**: opening the window
before the host exists would save almost nothing in a dev run, and was not done. The same recording shows, on the UI
thread, Direct3D choosing an adapter and creating its device from 2.47 to 2.81 s, the window shown at 3.19 s and Home
composed from 3.25 s; on the host's actor, sqlite-jdbc extracting and comparing its DLL (2.70-2.79 s) and the Wi-Fi sync
mDNS registration holding the actor from 4.48 to at least 5.09 s, with every queued command (Home's load among them)
behind it.

The packaged app was the real gap: its runtime carried only the JDK's own class archive (BOOT-03), so it loaded every
one of Riff's classes from the jars on every launch, the constructor above included, where the dev run maps them.

Fixes (this change):

- **Packaged class archive.** The installed launcher (`Riff.cfg`, not the soaked worker's) asks for
  `-XX:+AutoCreateSharedArchive -XX:SharedArchiveFile=$APPDIR/riff-app.jsa`: the first whole session writes it as it exits
  (about 90 MB, the dev run's size; written once, not on every exit), later launches map it. Tested with JDK 21.0.12: the
  JVM maps an archive after the app folder has moved, but never replaces one gone out of date after an update (it is
  read-only), and any early exit (a second launch, `--desktop-build-identity`, even `Runtime.halt`) writes one holding only
  its few classes. `PackagedClassArchive.check`, first thing in `main()`, removes an archive made for other jars or
  smaller than 20 MB; the next whole session writes a good one. Windows lets a mapped archive be deleted. An archive a
  smoke run leaves in the build image is removed before the MSI is made. Not yet done: the MSI does not remove the
  archive on uninstall (it is not an installed file), so it stays behind in `Riff App\app`; that needs a WiX change and the
  owner's install, upgrade and uninstall test.
- **sqlite-jdbc's DLL** is extracted from its own jar into `app/native` when the image is built, and `Riff.cfg` points
  sqlite-jdbc at it (`org.sqlite.lib.path`), so a launch no longer extracts and compares a copy in the temp folder.
- **Wi-Fi sync starts on its own thread** (`wifiSyncIo`), not on the host's actor, so commands are not queued behind the
  mDNS registration.
- Checked without installing anything: the 7 December 0.50.0 MSI unpacked with `msiexec /a` (an administrative extract,
  which registers nothing), its `Riff.cfg` given the new options, and `Riff.exe --desktop-build-identity` run twice (it
  prints and exits before any window or data access). The JDK's own archive still maps after the MSI round trip (which
  rounds file times to two seconds), the launcher expands `$APPDIR` in the new options, the first run wrote a 3.4 MB
  archive (the early-exit case the check removes), and on the second run every Riff class loaded came from it
  (`MainKt` included; 297 from the application archive, 932 from the JDK's, none from the jars). The installed 0.45.0 has
  no `classes.jsa` at all: BOOT-03 came on 7 December. Not checked: building the new image (the offline Gradle cache has
  lost Compose's `gradle-plugin-internal-jdk-version-probe-1.12.2.jar`, needed by `checkRuntime`, and no local copy
  exists), so the sqlite DLL extraction and the smoke-archive removal in `build.gradle.kts` have not run yet, and no whole
  session has written an archive in an installed layout.
- **`RIFF_STARTUP_TRACE`**, so the next real launches can say where the rest of the time goes (in particular `home-feed`
  against `overlay-done`, how long the start-up overlay waits for Home).

Not changed, with the reason: the window is not opened before the host (about 50 ms to gain, measured above); the
warm-up still waits for the processor to go quiet (5-20 s after start in the logs), as the start-up profile asked; the
overlay's own durations are the owner's design.

## The real window, and the catalog parser (late evening, 11 December 2026)

The owner allowed one visible launch to read `RIFF_STARTUP_TRACE`. Two dev runs (`:desktop:run -PriffDesktop=true`,
the owner's own profile, nothing played) from the worktree `riff-windows-perf-bottlenecks-9bd3ce`: run 1 with no class
archive yet (it wrote the 97 MB `build/cds/riff-app.jsa` as it closed), run 2 mapping it, with `-PriffJfr`. Another
session's Gradle build kept the machine at 98-100 % CPU throughout (JFR `jdk.CPULoad`; Riff itself 44-65 %), so these
are loaded-machine numbers. Milliseconds since the JVM started:

| Phase | Run 1 (no archive) | Run 2 (archive) |
|---|---|---|
| `main` | 1,259 | 1,272 |
| `instance` (single-instance lock) | 6,609 | 1,622 |
| `bootstrap` | 8,253 | 1,785 |
| `app` (Compose's `application {}`) | 17,471 | 1,885 |
| `host` built / `host-joined` | 11,741 / 17,471 | 1,903 / 1,903 |
| `window-frame` (first frame, the wave starts) | 42,758 | 3,104 |
| `library` / `initialized` | 17,338 / 42,194 | 3,358 / 4,279 |
| `shell-composed` (workspace laid out under the wave) | 54,295 | 4,244 |
| `home-feed` (Home has its feed) | 58,317 | 5,613 |
| `dissolve` (the logo starts to fade) | 62,022 | 8,766 |
| `overlay-done` / shell ready | 67,064 / 67,520 | 10,545 / 10,698 |

What this says:

- **The class archive is most of a cold launch.** Without it, every phase that loads code took 5-25 times longer:
  the window's first frame came at 42.8 s instead of 3.1 s. The packaged app had no such archive until this week's
  change (`Riff.cfg`, `PackagedClassArchive`), so an installed Riff's launches looked like run 1, not run 2.
- **The window still does not wait for the host** (`host-joined` = `app` + 18 ms in run 2), as the 14:31 recording said.
- **What is left is the start-up overlay, not loading.** In run 2 Home had its content at 5.6 s, but the logo began
  to fade only at 8.8 s and was gone at 10.5 s. The wave is 740 ms and the fade 253 ms by design; they took 5.66 s and
  1.78 s because each frame may advance them by at most 25 ms (`STARTUP_MAX_FRAME_STEP_NANOS`, kept on purpose so a stall
  never skips the wave), and frames on this saturated machine came about every 170-190 ms while the workspace composed
  and loaded beneath the wave. On a quiet machine the frames are faster and the overlay shorter, but the clamp means the
  overlay always lasts at least 30 frames + 11 frames, however slow each is. **Owner, 12 December 2026: allow 100 ms a frame.** The limit is now 100 ms (8 + 3 frames at least): at this run's ~180 ms frames the wave and fade would have taken about 2 s instead of 7.4 s, and a stall still moves them by at most 100 ms (`DesktopStartupAndArtworkTest`). Not yet re-measured in the window.
- **The page warm-up runs in the real app:** the quiet wait ended after 8.3 s, then the ten pages took 8.0 s off screen
  (Search 538 ms, Settings 773, This PC 683, Wi-Fi sync 515, Charts 359, Encore 1,048, Downloads 1,645, History 1,074,
  Account 540, Diagnostics 654), then the player (807) and album (1,175).
- **While the wave played (3.1-10.6 s) Riff's busiest background work was parsing YouTube Music's JSON:**
  `parseCatalogCards`, `RendererIndex`, and writing JSON back out as text (`JsonObject.toString`, `StringBuilder.append`,
  `joinToString`) were about a third of the background threads' samples, competing with the UI thread for the processor.

### The catalog parser

`CatalogParseMeasurement` (`-PriffBench=parser -PriffBenchProfile=<folder>`) parses saved pages with
`parseDesktopCatalogPage` and `parseCatalogCards` and prints a digest of every result. Over the 67 pages of the owner's
`catalog_page` cache (32 MB; copied to a scratch folder, never committed), a JFR profile of the parser found three costs,
all fixed without changing any answer (the digest is the same before and after):

- The renderer index remembered one large tree per thread. A page parse asks about the response, then a large shelf
  inside it, then the response again, so each return walked the whole response once more and rebuilt its index. Four
  trees are remembered now.
- `parseDesktopCatalogPage` wrote the whole response out as text (up to 1.3 MB) to run the country-restriction pattern
  over it, before writing it out again for `raw`. The response's strings are searched instead (`jsonHasString`).
- Every list row was written out as text (`item.toString()`) to look for the LIVE and podcast markers, for every row of
  every page. The row's strings are searched instead, and only for a row that can become a card. The lockup's live badge
  likewise. A row's `musicVideoType` is looked up once, not three times, and the 11-character id pattern is compiled once.

| 67 saved pages, 10 passes | Before | After |
|---|---|---|
| median | 10,619 ms | 5,858 ms |
| fastest | 8,626 ms | 4,633 ms |
| result digest | `1811735a…` | `1811735a…` (same) |

`CatalogParserSpeedTest` holds that the string search answers as the text did (escaped quotes, keys, nested arrays),
that a country notice inside the response still stops the page, and that the remembered indexes answer as a full search.

### After the 100 ms limit (12 December 2026, owner's yes to a launch)

Not measured cleanly yet. Run 3 had no archive (the jars had changed), so it was cold: shell ready at 73.6 s. Run 4 mapped
the new 82 MB archive: `window-frame` 3,662, `home-feed` 5,747, `dissolve` 9,042, `overlay-done` 19,013, shell ready
19,253 ms. That fade (253 ms by design) took 10 s, but the machine was at 99-100 % CPU throughout (JFR `jdk.CPULoad`) from
another session's test lane, Riff got 21-54 % of it, and the UI thread ran Java for under a second of those 10 s
(48 samples): it was starved, not busy. The same comparison needs a quiet machine.

Run 5 (12 December 2026, morning, owner: "machine is quiet"; same archive as run 4, with `-PriffJfr`): `main` 4,984,
`window-frame` 7,231, `home-feed` 8,944, `dissolve` 9,965, `overlay-done` 11,740, shell ready 11,855 ms. The JVM itself took
5.0 s to reach `main()` (1.3 s in run 2): JFR's first event is at 4.93 s, so the time went before any Java ran, most
likely the first read of the 82 MB archive written hours earlier (no longer in the file cache, and new to the virus
scanner). Riff used 38-61 % of the processor and the machine 79-98 % overall. Measured from `main()`, against run 2:

| From `main()` | Run 2 (25 ms limit) | Run 5 (100 ms limit) |
|---|---|---|
| window's first frame | 1.83 s | 2.25 s |
| Home has its feed | 4.34 s | 3.96 s |
| logo starts to fade | 7.49 s | 4.98 s |
| overlay gone | 9.27 s | 6.76 s |
| wave (740 ms by design) | 5.66 s | 2.73 s |
| fade (253 ms by design) | 1.78 s | 1.78 s |
| Home ready → overlay gone | 4.93 s | 2.80 s |

The wave now ends about 1 s after Home has its feed instead of 3.2 s. The fade did not get shorter: the workspace is left
undrawn beneath the opaque overlay until the fade starts (owner, 11 December), so the fade's first frames draw the whole
workspace for the first time and come about 600 ms apart. Drawing the workspace earlier beneath the logo would shorten
it, at the cost of the wave's smoothness that rule protects.

### Home drawn beneath the logo before the fade (12 December 2026, owner: "yes, try it")

`DesktopStartupOverlay` now calls `onRevealShell` once the wave has played and the shell is laid out and settled: Main.kt
draws the workspace from then on (`shell-drawn` in the trace) while the logo is still opaque, and the logo holds
`STARTUP_SHELL_DRAW_FRAMES` (2) frames before it fades. Run 6 wrote a new archive (cold: shell ready 34.5 s); run 7 mapped
it (machine 94-100 %, Riff about half of it):

| From `main()` | Run 5 (fade carries the first draw) | Run 7 (first draw beneath the logo) |
|---|---|---|
| window's first frame | 2.25 s | 1.86 s |
| Home has its feed | 3.96 s | 3.81 s |
| workspace first drawn | 4.98 s (as the fade starts) | 4.86 s (under the logo) |
| hold over the first draw | none | 1.53 s |
| fade (253 ms by design) | 1.78 s | 0.34 s |
| overlay gone | 6.76 s | 6.74 s |
| Home ready → overlay gone | 2.80 s | 2.92 s |

Shell ready was 8.2 s overall in run 7 (`main` at 1.38 s), the fastest launch recorded, but the overlay ends at the same
time as in run 5: the first draw costs about 1.5 s wherever it happens. It no longer stutters the fade (0.34 s, against
1.78 s at ~600 ms a frame); the logo holds still over it instead.

Where those 1.5 s go (run 7 JFR, 6.24-7.78 s): the UI thread ran almost no Java (6 samples) and was parked in
`ForkJoinPool.managedBlock` for 1.1 s (waits of 65, 123, 178, 213 and 513 ms), while `skiko-dispatcher-to-block-on` sat in
`Direct3DContextHandler.flush`: Skia submitting Home's first full frame to Direct3D, building its pipelines and uploading
its pictures. This is the GPU first-use cost the original audit suspected (hypothesis A.4); off-screen measurements, which
draw on the processor, never see it. After the fade, the same waits are ~10 ms a frame. Also seen: the Java Access Bridge
thread (`AccessBridge.runDLL`) was running, as it should: Windows reported a screen reader (`SPI_GETSCREENREADER` = 1 on
this laptop, set by some other program), which is the condition 0fc0313f loads it on.

### A smooth start-up animation (12 December 2026, owner: "the animation that plays still lags a lot")

Every frame of the start-up overlay is now logged (`RIFF_STARTUP_FRAMES`: per phase, each gap between frames, and for a
gap over 50 ms the UI thread's own processor time in it), and `RIFF_STARTUP_SAMPLER=1` adds the UI thread's stack every
4 ms, printed for each slow frame (`RIFF_SLOW_FRAME`); Java Flight Recorder samples the UI thread too rarely for this.
What the log found, and what was changed (runs 13-31, the user's maximized window, dev build with the class archive):

| Cause | Evidence | Change |
|---|---|---|
| The workspace was composed during the wave | wave frames of 150-730 ms, almost all of it UI-thread processor time (run 13) | the workspace is composed after the wave, beneath the finished logo; the host, library and Home's feed still load in the background while it plays |
| Riff's caption chrome, installed just after the window shows, made the window lay itself out again at its new client size | the wave's first frame, 300-430 ms in `SkiaLayer.reshape` from `ComposeContainer.setBounds` (runs 21, 23) | the wave waits (a second at most) for the chrome, then two frames, on the plain backdrop |
| Direct3D built the pipelines of each shape the first time it was drawn | the render loop paused 75-100 ms twice mid-wave with the UI thread idle (runs 21, 23); a warm-up drawn into a layer did not help (its pixel format differs) | one frame on the plain backdrop draws five stages of the wave straight onto the window under a 99.9 % cover; the wave's clock starts a frame later |
| Home's first draw spilled into the fade | fade frames of 80-200 ms (runs 27, 28) | the logo is 99.9 % opaque over the workspace while it is first drawn, and the fade waits for four smooth frames (a second at most) |
| (on a busy machine) Riff's background work competing with the UI thread | run 9, machine at 100 % | the UI thread and Skia's render threads run at Java priority 8 (Windows above normal); not measured separately |

| Overlay frames | Before (run 13) | After (runs 30, 31) |
|---|---|---|
| wave | 12 frames, 6 slow, longest 798 ms | 46 frames, none slow, longest 22-24 ms |
| fade | 14 frames, longest 188 ms | 10-12 frames, longest 37-130 ms |
| logo gone, from `main()` | 5.40 s | 5.31-5.73 s |

The waiting now happens while the logo holds still: about 0.55 s composing the workspace and about 1 s for Direct3D's first
draw of it. That second part is the "1.5 s" of the previous section: with cover pictures not drawn at all (an experiment,
not kept: runs 33 and 35 against 34 and 36) it was 0.83-0.84 s instead of 0.95-0.98 s, so pictures are about 0.1 s of it
and the rest is Direct3D building pipelines for Home's first frame, which only Skiko could keep between launches. Not
pursued.
