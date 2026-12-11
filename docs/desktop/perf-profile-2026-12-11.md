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
