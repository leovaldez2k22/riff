# Performance and resources (Q14)

What is measured, with what, on which build, and what has and has not been measured so far.

**Riff 1.0 beside 0.50.1, 27 December 2026.** The full Riff (`plus`), `benchmarkRelease`, on the owner's phone (vivo I2217, Android 16, 7.2 GiB) at 120 Hz, charging, battery 31 to 36 °C, thermal status 0, made-up content only. 1.0 is commit `cef66315`, with a Baseline Profile recorded that night (Listen, and for the first time Watch) and merged with the rules from before (94,777). 0.50.1 is the tag, built and measured the same night with its own test app. Evidence for 1.0: `artifacts/quality/lanes/benchmark-20261226T224111Z` (local).

| Measured (P50 · P95) | 0.50.1 | 1.0 |
| --- | --- | --- |
| Cold start to a usable shell | 2,151 · 2,258 ms | **2,032 · 2,170 ms** |
| First frame | 548 · 620 ms | **475 · 610 ms** |
| Without the profile: usable, first frame | 2,274 · 2,344, 570 · 642 ms | 2,124 · 2,222, 476 · 557 ms |
| First sound of a downloaded song | 288 · 781 ms | 280 · 1,318 ms; again 285 · 375 and 309 · 1,702 ms |
| First sound, loopback without a limit | 260 · 1,373 ms | 278 · 1,140 ms |
| Home, frame CPU | 8.9 · 15.2 ms | 7.2 · 15.5; again 7.9 · 15.0 ms |
| A collection, frame CPU | 8.4 · 13.8 ms | 10.4 · 15.6; again 8.9 · 14.9 ms |
| Player and queue, frame CPU | 7.8 · 13.8 ms | 7.7 · 13.5; again 7.9 · 14.4 ms |
| Missed frames: Home, a collection, player and queue (P50 of 5) | 6.6, 12.9, 9.4 % | 10.3, 18.9, 9.1 %; again 7.7, 9.4, 9.7 % |
| Watch's Home, missed frames (P50 of 5) | none | **1.7 %; again 2.8 %** |
| Memory, growth over ten journeys | 353 to 418 MB | 364 to 432 MB |

- **Nothing got slower than 0.50.1; starting got about 0.1 s faster.** Two runs of 1.0 differ from one another as much as from 0.50.1, so the frames say "the same", not more.
- Three budgets are missed, and 0.50.1 misses the same ones: cold start (2,000 ms, set with the small Riff; about 1.5 s of it is the logo's animation, which `ReportDrawnWhen` waits for), missed frames at 120 Hz (accepted with Kyant, 23 November), and memory growth.
- Memory levels off: over forty journeys 409, 467, 465, 465, 472 MB. A cache fills up once, most of it pictures (graphics +36 MB). Not a leak.
- **Open:** about one first sound in ten comes a second late, in both versions and in every kind of playback. The cause was not looked for.
- The six actions stay under 104 ms (150 allowed), the 2,000-entry queue takes 125 ms (2,000 allowed), a controlled online start 425 ms (3,000 allowed). `MainThreadAudit` and `JourneyCheck` pass.

**Kyant 9.1 & Tier R budgets with regenerated Baseline Profile, 23 November 2026.** Riff `benchmarkRelease` on the owner's phone (vivo I2217, Android 16 / API 36, 7.2 GiB RAM) at the panel's **120 Hz** (directly comparable to E2 below). Baseline Profile regenerated on the same phone (`73,185` rules including `356` Kyant rules and `7,073` `com.musicglass` rules, up from `31,106` / `0` Kyant; `BenchmarkFeed` and `ToneServer` excluded). Evidence: `artifacts/device/night-2026-11-22/kyant-bench-{on,off}/`, `artifacts/device/night-2026-11-22/tier-r-bench/`, `artifacts/device/night-2026-11-22/api-matrix/`.

**9.1 Kyant glass ON vs OFF vs E2 pre-Kyant baseline (120 Hz, Riff):**

| Journey (CPU P50 · P90 · P95 · P99 / overrun P50 · P95, ms) | E2 pre-Kyant (glass on) | Kyant (glass on) | Kyant (glass off) |
| --- | --- | --- | --- |
| Home scroll (profile) — CPU | 7.2 · 9.6 · 12.0 · 15.0 | **9.9 · 13.1 · 14.4 · 17.2** | 6.3 · 10.5 · 10.9 · 24.2 |
| Home scroll (profile) — overrun | −1.6 · 3.7 | **−0.7 · +5.8** | −1.9 · +5.9 |
| Home scroll, no profile — CPU | 9.2 · 12.3 · 13.2 · 18.0 | **11.8 · 16.4 · 17.9 · 23.7** | 7.1 · 11.3 · 12.4 · 14.7 |
| Collection scroll — CPU | 6.8 · 10.0 · 11.3 · 12.9 | **7.8 · 13.2 · 14.6 · 18.3** | 6.0 · 8.6 · 9.6 · 10.6 |
| Collection scroll — overrun | −2.6 · +0.8 | **−3.0 · +3.4** | −5.7 · −2.4 |
| Player and queue — CPU | 6.7 · 8.3 · 9.4 · 13.0 | **7.3 · 9.9 · 11.2 · 16.0** | 6.2 · 7.9 · 8.7 · 13.4 |
| Player and queue — overrun | −3.2 · +0.3 | **−3.1 · +3.9** | −4.9 · −0.1 |

Kyant glass adds about +3.6 ms CPU median on Home (+2.7 ms vs E2), +1.8 ms on Collection (+1.0 ms vs E2), and +1.1 ms on Player & queue (+0.6 ms vs E2); all three medians stay under the 120 Hz frame budget (negative P50 overrun). **Owner accepted 9.1's cost on 23 November 2026.**

**9.3 Tier R budgets after Baseline Profile regeneration (`check_performance.py summary --tier R --refresh-hz 120`):**

| Budget (Tier R, I2217 API 36, 120 Hz) | Measured | Budget | Verdict |
| --- | --- | --- | --- |
| Cold start to usable shell, p95 (`n=20`) | **1,964.2 ms** (p50 1,910.7; without profile p95 2,202.3; first frame p95 492.9 vs 648.4) | 2,000 ms | **PASS** |
| Six actions, p95 (`n=30/60`) | player_open **25.7**, player_close **21.8**, queue_open **65.5**, queue_close **38.2**, play_toggle **38.0**, skip **74.9 ms** | 150 ms | **PASS** |
| 2,000-entry queue, p95 (`n=20`) | **221.0 ms** (main thread 14.6 ms; encode 63.9, decode 91.3) | 2,000 ms | **PASS** |
| Local bundle first audio, p95 (`n=20`) | **300.1 ms** | 500 ms | **PASS** |
| Controlled online first audio, p95 (`n=20`) | **300.5 ms** | 3,000 ms | **PASS** |
| Memory over 10 journeys (`MemoryCheck`) | **173.3 → 167.2 MB** (**−6.1 MB**) | +20 MiB | **PASS** |
| Missed-deadline frames at 120 Hz (`n=5`) | homeScroll **12.5 %** (without profile 20.8 %), collectionScroll **19.9 %**, playerAndQueue **8.0 %** | 3 % (Q18-030 / 9.1 accepted) | Accepted with 9.1 |

**9.2 API 31 / 33 / 36 platform matrix (23 November 2026):**
- **API 31 (Android 12 headless emulator `riff-glass-31`):** Riff `KyantSurfacesDeviceTest` PASS (1/1), `EditionJourneysDeviceTest` PASS (2/2 on Riff & Plus), `WifiSyncDeviceTest` PASS (2/2 on Riff & Plus — caught and fixed `NoSuchFieldError: BigInteger.TWO` in `SyncCrypto.kt`, replaced with `BigInteger.valueOf(2)`).
- **API 33 (Android 13 headless emulator `riff-glass-33`):** Riff `KyantSurfacesDeviceTest` PASS (1/1), `EditionJourneysDeviceTest` PASS (2/2 on Riff & Plus), `WifiSyncDeviceTest` PASS (2/2).
- **API 36 (physical I2217 phone):** full phone-night & daytime suites (Kyant 21/21, ShellLook 31/31, Cache Stages 0–6 & 4b, WifiSync Riff & Plus 2/2, Automix 60-blend release longrun + live listen, Tier R benchmarks) PASS.

**E2 glass baseline, 12 November 2026 (before Kyant).** Riff `benchmarkRelease` built from 3a5b397 (Batch E), owner's
phone (vivo I2217, Android 16) at the panel's 120 Hz, `FrameBenchmark`, 5 iterations a test, each run with glass as
installed and with `-e riff.glass off` (Solid controls). Not in aeroplane mode: changing it is a phone setting, left to
the owner, so the notification's cover request and a mood photo may have reached the network. Charging, battery
35 °C, no thermal throttling reported. Evidence: `artifacts/quality/e2-glass-2026-11-12` (the two instrumentation
outputs, and the glass-off `benchmarkData.json`; the glass-on JSON was overwritten by the second run, so its figures
are from its instrumentation output).

| Journey (frame CPU time / overrun, ms, P50 · P90 · P95 · P99) | Glass on | Glass off |
| --- | --- | --- |
| Home scroll (profile) — CPU | 7.2 · 9.6 · 12.0 · 15.0 | 6.1 · 8.0 · 8.6 · 10.6 |
| Home scroll (profile) — overrun | −1.6 · 1.9 · 3.7 · 7.3 | −2.0 · −0.1 · 0.4 · 13.5 |
| Home scroll, no profile — CPU | 9.2 · 12.3 · 13.2 · 18.0 | 8.3 · 11.0 · 12.1 · 13.7 |
| Home scroll, no profile — overrun | −0.6 · 6.2 · 6.6 · 15.2 | −1.8 · 0.7 · 1.9 · 5.4 |
| Collection scroll — CPU | 6.8 · 10.0 · 11.3 · 12.9 | 5.7 · 8.4 · 9.0 · 13.3 |
| Collection scroll — overrun | −2.6 · 0.3 · 0.8 · 4.2 | −5.6 · −3.1 · −2.7 · 2.5 |
| Player and queue — CPU | 6.7 · 8.3 · 9.4 · 13.0 | 6.1 · 7.6 · 8.4 · 13.8 |
| Player and queue — overrun | −3.2 · −0.9 · 0.3 · 12.6 | −4.9 · −2.1 · −0.8 · 10.8 |

At 120 Hz a frame has 8.33 ms; a positive overrun is a missed deadline. Glass costs about 1 ms of CPU a frame at the
median and 1–3.5 ms at P90–P95 on the scrolling screens; the player and queue differ least. Five iterations is few:
treat differences under about 1 ms as noise. This is the baseline Kyant (Phase 6) is compared with.

**29 October 2026, feat/next-features: unsolved.** A benchmark lane on the same phone measured frames 2–4× worse than the table below and cold start at 1,990 ms p95. rc10's code, rebuilt and run on the phone that day, measured about as badly (Home 18.9 %, collection 20.6 %, player and queue 25.9 %), so the table below is not reproducible on the phone as it is now; the cause was not found and the owner stopped the investigation. The table stays as rc10's record. Details and evidence: the plan's implementation log, "Phone benchmark (29 Oct)".

**Status on 24 October 2026 (0.10.0, measured on rc10).** Tier R is measured on the owner's phone (vivo I2217,
Android 16, 7.2 GiB) with the benchmark lane on rc10's code (089fe54); rc11 and 0.10.0 change only colours (the
artwork tone and the collection title block), which no budget measures. Evidence:
`Riff\artifacts\quality\lanes\benchmark-20261024T102331Z` (local, not committed).

| Budget (Tier R) | Measured | Budget | Verdict |
| --- | --- | --- | --- |
| Cold start to a usable shell, p95 | 1,788 ms (1,870 ms without the profile; first frame 459 ms) | 2,000 ms (owner, 21 Oct) | PASS |
| 2,000-entry queue, p95 | 369 ms (main thread 205 ms) | 2,000 ms | PASS |
| Local bundle first audio, p95 | 294 ms | 500 ms | PASS |
| Controlled online first audio, p95 | 263 ms | 3,000 ms | PASS |
| Six action timings (player, queue, toggle, skip) | 31 Oct, 0.20.0 branch, owner's phone at thermal 1: player open 18.4, close 18.9, queue open 72.1, close 40.0, play/pause 46.5, skip 77.0 ms (30 samples each) | 150 ms | PASS |
| Missed-deadline frames at 60 Hz: Home, a collection, player and queue | 8.0 %, 7.0 %, 17.1 % | 2 % | FAIL (Q18-030, left as is by the owner) |
| Memory over 10 journeys | +5.4 MB of 22.1 MB allowed; three blocks of 10: 210.0, 210.0, 218.2, 221.8 MB | 10 % or 20 MiB | PASS (Q18-073) |

Earlier phone runs: frosted glass at 20 % cost Home scroll 1.67 % janky frames against 1.33 % with it off (rc6,
by hand, B6); battery three 2-hour runs on 23 October, about 3 % an hour streaming or from downloads and 2.5 %
idle (recorded as measured, no budget: vivo's counter is not mAh and its stats cannot be reset); soaks: 2 hours
offline (19 Oct) PASS with no memory growth, 4 hours live (23 Oct, B9) PASS on stability, accepted by the owner
with the single-reading memory rule's FAIL noted (medians of the first and last hour both about 334 MB). Not
measured: Tier L (no such phone), frames at 120 Hz as a verdict, and the API matrix beyond the I2217 and the
emulators. The sections below are the Q14 to Q17 record and are kept as written.

**Status on 15 October 2026 (Q17, 0.10.0-rc1): unchanged since Q14.** Still no budget measured on a phone;
no phone has been available. The release APK grew from 26.89 MiB (Q14) to 26.95 MiB (28,263,130 bytes, Q16B)
and stays under the 40 MiB ceiling. Q16A and Q16B added per-letter lyric drawing; its frame cost is one of the
unmeasured budgets (the player and lyrics journey on Tier R). The cold-start finding below still awaits a
product decision.

**State on 12 October 2026: no budget has been measured on a phone.** Every timing, frame, battery and soak
gate below is BLOCKED until the benchmarks are run on the two physical tiers. What exists is the tooling, a
shipped Baseline Profile, the checks that do not depend on a phone's speed (APK size, profile packaging,
main-thread disk and network), and one defect the journeys found and this package fixed. Nothing in this file
is a claim that Riff is fast.

## Tooling

| Piece | Version | Where |
| --- | --- | --- |
| Jetpack Macrobenchmark (`androidx.benchmark:benchmark-macro-junit4`) | 1.5.0 | `:benchmark` |
| Baseline Profile Gradle plugin (`androidx.baselineprofile`) | 1.5.0 | `:app`, `:benchmark` |
| UI Automator (comes with Macrobenchmark) | 2.4.0 | `:benchmark` |
| `androidx.profileinstaller` | 1.4.1 | `:app` (shipped) |

Checked against developer.android.com on 12 October 2026: 1.5.0 is the current stable release of the benchmark
libraries and the plugin; the plugin asks for Android Gradle Plugin 8.0 or newer (the project uses 8.13.2);
profile generation needs a rooted emulator or device below API 33, or any device from API 33.

`:benchmark` is a `com.android.test` module. It holds tests only and nothing from it is in any app build. It
is the one exception to ADR-Q01 (single `:app` module), and it is the plan's own requirement.

## The build that is measured

The plugin derives two build types from `release`:

- `benchmarkRelease`: shrunk and obfuscated like release, not debuggable, profileable. This one is measured.
- `nonMinifiedRelease`: not shrunk. The Baseline Profile is collected from it, and the main-thread audit uses
  it because its stack traces can be read.

Both differ from release in three ways, all set in `app/build.gradle.kts`:

1. The package id is `com.musicglass.personal.benchmark`. Neither can install over Riff or see its data.
2. They include `app/src/benchmarkFeed`: a fixture feed. Provider requests are answered from the invented
   pages of `app/src/test/resources/quality/provider`; every song is one generated 30 second tone and every
   artwork a generated picture, both served from the app's own process on 127.0.0.1; the session is synthetic.
   A benchmark therefore measures the app and never a network or an account.
3. Their manifest allows cleartext to 127.0.0.1 only, and declares the feed's provider, which only the shell
   can call.

`scripts/quality/check_performance.py apk` fails a release APK that contains any part of the feed.

Two things still reach for the network in these builds: the media notification asks `i.ytimg.com` for a cover
by video id, and a Home mood photograph may be asked for. **Run the benchmarks in aeroplane mode**, so that no
request for an invented id leaves the phone and no real latency enters a number. The loopback server works in
aeroplane mode.

### Feed switches

```
adb shell content call --uri content://com.musicglass.personal.benchmark.benchmark-feed --method <m> --arg <v>
```

| Method | Value | Read |
| --- | --- | --- |
| `strict` | `on` / `off`: the platform thread policy (disk and network on the main thread are logged) | at process start |
| `latency` | milliseconds before each audio answer | at process start |
| `rate` | audio bytes per second, 0 for no limit | at process start |
| `tracks` | rows in every playlist page, up to 2,000; 0 for the fixture as it is | at each request |
| `glass` | `on` / `off`: off writes the app's Solid controls setting, so no glass is drawn (E2 baseline) | at the next start |

`-e riff.glass off` on the instrumentation command makes `cleanSlate()` set `glass off` after the first start,
so every benchmark in the run measures without glass.

The benchmarks set these themselves.

## What the app marks

`PerfTrace` (in `:app`) writes sections to the system trace. When nothing is tracing, each call is one check.

| Section | From | To |
| --- | --- | --- |
| `riff:player_open`, `riff:player_close`, `riff:queue_open`, `riff:queue_close` | the handler of the tap | the first frame drawn after it |
| `riff:play_toggle` | the transport request | the frame that shows the new play state reported by the player |
| `riff:skip` | the request for the next entry | the frame that shows the new entry |
| `riff:queue_prepare` | a request that replaces the queue | the playback service's answer |
| `riff:queue_io_encode`, `riff:queue_io_decode` | writing, and reading back, the queue file (off the main thread) | |
| `riff:queue_main` | the service building and setting the queue (main thread) | |
| `riff:first_audio` | a request that replaces the queue and plays | the frame after the player reports that it is playing |

A section opens in the handler, so the time the system took to deliver the touch is not in it.
`first_audio` ends when the player reports playing and the screen shows it; it is slightly later than the
first sample leaving the speaker's buffer and never earlier.

The start is complete (`reportFullyDrawn`, Macrobenchmark's `timeToFullDisplayMs`) when Home shows its shelves
**and the startup logo has gone**. That is the "first usable shell".

## Budgets and how each is measured

Tier R: an iQOO I2217-class ARM64 phone. Tier L: a physical phone with 4 GB of RAM or less. An emulator is not
a tier.

| Budget | R | L | Protocol | Measured by |
| --- | --- | --- | --- | --- |
| Cold start to first usable shell, p95 | 2.0 s | 3.0 s | 20 cold launches, fixture feed | `StartupBenchmark.coldStartWithBaselineProfile`, `timeToFullDisplayMs` |
| Player or queue action to responsive visible state, p95 | 150 ms | 250 ms | 30 of each action | `ActionBenchmark.playerAndQueueActions`, six sections |
| Missed-deadline frames at 60 Hz | 2% | 5% | 5 warmed loops | `FrameBenchmark` (`homeScroll`, `collectionScroll`, `playerAndQueue`), `missedDeadlinePercent` |
| Missed-deadline frames at a high refresh rate | 3% | 3% | 5 warmed loops | the same, on a display running above 60 Hz |
| 2,000 entry queue prepared, p95 | 2 s | 4 s | 10 runs, IO and main phases apart | `ActionBenchmark.queueOfTwoThousand` |
| Complete local bundle to first audio, p95 | 500 ms | 800 ms | 20 starts | `ActionBenchmark.firstAudioLocalBundle` |
| Controlled online first audio, p95 | 3 s | 5 s | 20 starts, 100 ms latency, 5 Mbit/s | `ActionBenchmark.firstAudioOnline` |
| Release APK, by edition | Riff 30 MiB (owner, 12 Nov 2026; was 16 MiB); Riff+ no limit (owner, 8 Nov 2026) | same per-edition rule | every release build | `check_performance.py apk --edition riff\|plus` |
| App-owned network on the main thread | none | none | warmed journey | `MainThreadAudit` |
| Avoidable disk access on the main thread, warmed journey | none | none | warmed journey | `MainThreadAudit` |
| Retained memory growth | max(10%, 20 MiB) | same | short run here; the soaks are the real test | `MemoryCheck`, and the soaks |

`missedDeadlinePercent` is the share of the app's frames that the platform's frame timeline records as
finished after their deadline. `FrameTimingMetric` is reported beside it; its percentiles of overrun cannot
give a percentage of frames.

Every benchmark and check starts from a cleared app that has been opened once (`cleanSlate`), so two runs are
comparable. `check_performance.py summary` turns the result files into a table with n, p50, p95, budget and a
verdict. It gives PASS or FAIL only for a physical device with at least the protocol's number of samples;
an emulator's rows read `NOT EVIDENCE` and too few samples read `INSUFFICIENT`.

The startup benchmark and `homeScroll` are also run with nothing compiled
(`coldStartWithoutProfile`, `homeScrollWithoutProfile`); the difference is what the Baseline Profile is worth.

Live-provider startup is not a budget and is not measured here. If it is ever reported, it is reported apart
from these numbers, with the network it was taken on.

## The Baseline Profile

`app/src/main/generated/baselineProfiles/baseline-prof.txt`, 31,341 rules, committed as source. It was
collected by `BaselineProfileGenerator` (`BaselineProfileRule`) over: cold start to the usable shell, a Home
scroll, the invented playlist opening, playing and scrolling, the mini player expanding to the full player,
the queue opening and scrolling, and both closing. Fixture content only.

Collected on 12 October 2026 from `nonMinifiedRelease` on the disposable API 31 emulator (rooted `adbd`, which
API 31 needs). Where it was collected does not matter to a profile in the way it matters to a timing: a
profile lists the classes and methods the journeys used.

How it was collected this time, and why not by the Gradle task: `:app:generateReleaseBaselineProfile` drives
the device through AGP's test runner, whose artifacts (`com.android.tools.utp`, 31.13.2) are not in this
project's offline Gradle cache. The generator was therefore started with `am instrument`, the file pulled with
`adb pull`, and written into place by `check_performance.py adopt`, which drops the rules for the feed's own
classes exactly as the plugin's `filter` in `app/build.gradle.kts` would. The collection is the official rule;
only the orchestration differs. With network access the one command does all of it:

```
adb root    # below API 33 only
gradlew :app:generateReleaseBaselineProfile -PriffBenchmarkOnEmulator   # drop the flag on a phone
```

Verified on the release build of this package: the APK holds `assets/dexopt/baseline.prof` and
`baseline.profm`, is 26.89 MiB, and holds no part of the feed (`check_performance.py apk`, in the Q14 evidence).

Not verified: what the profile is worth. That is the with/without comparison above and it needs a device whose
tracing works. Regenerate the profile after a change to the shell, the player, the queue or a collection
screen; `check_performance.py apk --profile` fails if the committed profile loses the journey classes.

## What was run, and where

The disposable emulator (API 31, `sdk_gphone64_x86_64`, network off, synthetic identity only) is the only
device this package has run on. Installing on a phone was not authorized.

| Check | Result on the emulator | Counts as |
| --- | --- | --- |
| `JourneyCheck` (6 journeys: every step the benchmarks take, untimed) | 6 of 6 pass | the journeys work on API 31 |
| `MainThreadAudit` | 0 violations in the warmed pass; none of any kind is a network violation | evidence for API 31: behaviour, not speed |
| `MemoryCheck` | noisy, see below | not a verdict |
| `BaselineProfileGenerator` | passes, 31,406 rules collected | the shipped profile |
| `StartupBenchmark`, `FrameBenchmark`, `ActionBenchmark` | **cannot run**: the image's system tracer (`traced_probes`) dies with SIGILL when tracing starts, so Macrobenchmark stops with "did not detect tracing on" | nothing |

Because no trace could be recorded, the two custom metrics (`SectionMetric`, `MissedDeadlineMetric`) and the
`summary` parser have been compiled and unit-tested but **never run against a real trace or a real result
file**. The first phone run is also their first real test; if a metric comes back empty, look there first.

### Main-thread audit, in full

The policy was on (it logged 24 disk reads during cold start and the first pass, all of them reads of
preference files while objects are built: `ProviderSessionManager`, `MoodPhotos`, `LyricsRepository`,
`AppPlayerConfigRepository`, `AudioTransitionCoordinator`, `removeRetiredContent`, `StartupLogo`). After every
screen had been visited once, the second pass through Home, the collection, the player, the queue, play, pause
and skip logged none. The cold-start reads are not in the "warmed journey" budget; they are a cost of the
start and belong to the cold-start number.

### Memory, in full

PSS over blocks of ten journeys, 200-entry queue, emulator:

- Read in the foreground: 107.8 to 132.2 MB over the first ten (24.3 MB, over the 20 MiB allowance); in a
  second run 117.9, 126.9, 139.3, 137.5, 130.1 MB over forty.
- Read after ten seconds in the background: 114.6, 122.3, 143.3, 127.1, 149.2 MB over forty (7.6 MB over the
  first ten).

The Java heap swings between 15 and 36 MB depending on when the runtime last collected, and returns to
15-17.5 MB at its low points; the native heap moves between 33 and 40 MB. Nothing here shows a steady climb,
and nothing here rules one out: the reading is noisier than the allowance. The budget is decided by the soaks.

**D8, playback RAM on the owner's phone, 12–13 November 2026.** Riff+ debug side by side
(`com.musicglass.personal.debug`, 3a5b397), signed in, autoplay, media volume 0. `dumpsys meminfo` every 30 s;
evidence in `artifacts/quality/d8-ram-2026-11-12` (`samples.csv`, `heapalloc-skips.csv`, `meminfo-player-open.txt`).

- Total PSS while playing was 716–840 MB, open player or not. Java heap 25–70 MB, graphics 90–170 MB
  (170 MB with the full player open).
- Native heap was the bulk. With the full player open, the heap had 750 MB allocated (`Heap Alloc`); 380 MB of that
  was resident and the rest swapped. Paused for twelve minutes, its PSS fell from 407 to 37 MB only because the
  kernel swapped the pages out, not because they were freed. Over ten song changes the allocation stayed at 749–752 MB:
  it is held, not a leak per song.
- Cause: Plus's beat model (`OrtBeatLogits`, Beat This! small0 on ONNX Runtime). A fresh process had 37 MB of
  native heap; after the first 1,500-frame run it had 744 MB. The runtime's default CPU arena keeps the largest working
  set it ever needed, for the life of the session, and the session lives as long as the process.
- Fix (13 Nov): `setCPUArenaAllocator(false)`. Same check: 45 MB fresh, 65–67 MB after runs, steady over five songs.
  A chunk takes 1.47–1.54 s instead of 1.29–1.64 s. Turning memory-pattern planning off as well kept 66 MB and made a
  chunk 1.95 s, so it stays on. Riff (light beat model) does not have the runtime. The released Riff+ 0.30.0 has the
  arena and so the same 700 MB.
- Not measured: the transient peak during a run, which the arena hid. Sing's stem model (`Sing.kt`) also uses the
  default arena, but its session is closed when Sing ends.

**Device checks on the same night (new build, E7 + E11 + the arena fix).** Tap a song in a 198-song playlist:
the queue held all 198 (already loaded), the tapped song played, and the tap took 0.90 s to playing and 1.07 s until
audio advanced (D6). The search tap: 0.90 s to playing. Five taps on the seek bar: four rebuffered for 50–94 ms, one
landed inside the buffer and did not rebuffer. The streams were DIRECT, so SABR was not exercised. Recovery after
network loss was not checked: switching Wi-Fi or data is the owner's call. `dumpsys gfxinfo` over 20 s at 120 Hz:
the full player had frames at P50 8 ms, P90 9, P95 11, P99 16 (0.25 % janky); the lyrics screen had P50 15 ms, P90 18,
P95 19, P99 31 (0.63 % janky). That is the starting point for E9, the lyrics blur.

**E9, lyrics blur on and off (13 Nov, 02:54, Riff+ debug side-by-side, same song, word-synced lyrics playing,
`dumpsys gfxinfo` over 20 s, two runs each).** Blur on: P50 15 ms, P90 17–18, P95 21, P99 26 (0.91–1.21 % janky).
Blur off (the debug app's own `lyrics_blur` preference, restored afterwards): P50 15–16, P90 17, P95 19–20, P99 25–28
(0.62–1.09 % janky). The difference is within the run-to-run spread, so the blur is not the cost and E9 changes
nothing; the plan's fallback (blur only the two nearest lines) is not needed. Screenshots: `artifacts/quality/13nov-items/e9-lyrics-blur-on.png`, `-off.png`.

### Emulator timings, for the record only

Six cold starts of `benchmarkRelease`, read from the system's own log lines: first frame 0.55 to 0.80 s, fully
drawn 2.2 to 2.6 s. A software-rendered x86 emulator; not a tier, not evidence, and not to be compared with a
budget.

## Findings

1. **Fixed: opening the full player ended the app on Android 12 and 13.** The output row asked the selected
   route for its type (`MediaRoute2Info.getType`, API 34). On API 31 and 32, where the newer audio-device
   query is not used either, the call was always made and the process died with `NoSuchMethodError`. Found
   by the player journey on the API 31 emulator. `routeDeviceType` now asks only from API 34; below that the
   route's name decides the icon. `AudioRouteTypeTest` covers it. Lint's NewApi check did not report this
   call, so that check cannot be relied on to have found every such call.

2. **Settled by the owner, 21 October 2026: the cold-start budget is relaxed to 2.0 s on Tier R (3.0 s on Tier L)
   and the startup logo stays** ("it is fast enough"). The budget table and `check_performance.py` carry the new
   numbers; the 1,838 ms phone measurement below passes it. What led there: the cold-start budget on Tier R could
   not be met with the startup logo as it was. The logo runs for 1,150 ms and the app's first composition waits for the logo's first 740 ms
   (deliberately: the comment says the first composition must not stall the logo). The shell is therefore
   usable no sooner than about 1.15 s after the first frame, and the budget is 1.2 s from process start. This
   is arithmetic from `StartupLogo.kt`, not a measurement, but no phone creates a process and draws a first
   frame in 50 ms. The choices are: shorten or drop the logo on a cold start; compose the shell under the logo
   from the first frame and accept the risk the comment describes; or a product-level waiver that defines the
   budget from the first frame. This package changed nothing here and awards no credit for it. With system
   animations off or Reduce Motion on, the logo is skipped and the question does not arise.
   Measured on the owner's phone (I2217, Android 16, animations at 1x) on 21 October 2026, the first benchmark
   run there after Q18-023: first frame p95 548 ms, usable shell p95 1,838 ms with the Baseline Profile and
   1,950 ms without, over 20 cold launches each. The gap is the logo, as the arithmetic said.

3. Recorded, not a budget: 24 preference reads on the main thread during a cold start (list above).

## The optimization rules, checked against the code

| Rule | State |
| --- | --- |
| Profile before changing | No optimization was made on a guess. The one behavioural change is the crash fix. |
| No high refresh rate in the background | `MainActivity.onPause` sets the preferred refresh rate to 0; it is asked for again on resume and focus. Present before Q14. |
| Translators and recognizers released | `LyricsTranslation` closes its language identifier and translator in `finally`; `VoiceSearchController` destroys its recognizer. Present before Q14. |
| Lite stays reduced | Lite keeps a smaller image cache and 16-bit opaque covers (`ArtworkImageLoader`). Not otherwise re-audited here. |
| Performance Auto / Full / Reduced setting | Not added. The plan asks for it only if adaptive rendering turns out to be needed, and nothing measured says so yet. |
| Effect construction cached, reads narrowed; offscreen video and tail players released | **Not audited in Q14.** These need frame and memory profiles from a phone to say where the cost is; they stay open with the frame budget. |
| A failed budget needs an optimization or a product-level waiver | Finding 2 is waiting for exactly that. |
| Ship a Baseline Profile | Done, above. |

## BLOCKED, and how to unblock each

Written in Q14. Since then Tier R timings, frames, memory, battery, both soaks, and the API 31/33/36 functional matrix (23 Nov, above) have been run (status at the top); what is still blocked is Tier L (no <=4 GiB phone available) and a sustained-120 fps claim.

| Gate | Needs | Then run |
| --- | --- | --- |
| Every timing and frame budget, Tier R | the I2217-class phone, approval to install `com.musicglass.personal.benchmark` on it | the commands below |
| Every timing and frame budget, Tier L | a phone with 4 GB of RAM or less, the same approval | the same |
| API matrix 31 / 33 / 36 | a device or a working emulator image for each (the API 31 image here cannot trace) | the same; emulators give function, not budgets |
| Profile with/without comparison | any device whose tracing works | `StartupBenchmark`, `FrameBenchmark.homeScroll*` |
| Battery: three 2-hour runs | Tier R phone, unplugged, a measured discharge method | not scripted; a run without a trustworthy measurement stays BLOCKED rather than passing |
| Soaks: 4 hours live, 2 hours offline | Tier R phone; the live soak also needs an account, which this work may not use | not scripted |
| No sustained-120 fps claim | high-refresh frame results from a phone | until then no such claim is made anywhere; a display mode request is not a frame rate |

On a phone, in aeroplane mode, with system animations on, charged and cool:

```
gradlew :app:assembleBenchmarkRelease :benchmark:assembleBenchmarkRelease
adb install -r app/build/outputs/apk/benchmarkRelease/app-benchmarkRelease.apk
adb install -r benchmark/build/outputs/apk/benchmarkRelease/benchmark-benchmarkRelease.apk
adb shell am instrument -w -e class com.musicglass.personal.benchmark.JourneyCheck \
    com.musicglass.personal.macrobenchmark/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e androidx.benchmark.enabledRules Macrobenchmark \
    com.musicglass.personal.macrobenchmark/androidx.test.runner.AndroidJUnitRunner
adb pull /sdcard/Android/media/com.musicglass.personal.macrobenchmark/ results/
python scripts/quality/check_performance.py summary --tier R --refresh-hz 60 results/com.musicglass.personal.macrobenchmark/*benchmarkData.json
```

Keep the result JSON, the traces beside it, the phone's model, API level and build fingerprint, and the
revision of the build; the summary prints the first three. Run the frame benchmarks once at 60 Hz and once at
the panel's highest rate, and pass the rate that was in force as `--refresh-hz`. `gradlew
:benchmark:connectedBenchmarkReleaseAndroidTest` does the install, run and pull in one step where Gradle may
use the network once to fetch AGP's test runner.

`MainThreadAudit` and `MemoryCheck` run the same way by class name; install `app-nonMinifiedRelease.apk` for
the audit.

Edition split (7 November): the existing collected Baseline Profile is shared through `mergeIntoMain = true`. Generate future rules from Plus with `-PriffBenchmarkEdition=plus` and `:app:generatePlusReleaseBaselineProfile`. The synthetic build types remain `benchmarkRelease` and `nonMinifiedRelease`; the actual app variants are `riffBenchmarkRelease` / `plusBenchmarkRelease` and `riffNonMinifiedRelease` / `plusNonMinifiedRelease`. The benchmark module selects Riff by default through its missing-dimension strategy.
