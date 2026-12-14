# Overnight report: Android performance audit and 0.50.0-rc4 (11–12 December 2026)

Branch `nova/riff-android-perf-audit-a49e99`, local branch `phone-0.50.0-rc4` (same commit, `b29a259a`), both on top of rc3's `7f66ea91`. **Nothing was pushed, tagged or published; no account was written to; no signing key was made; the owner's phone was not used.** The full audit, with evidence and line references, is [docs/performance-audit-android-2026-12-12.md](../docs/performance-audit-android-2026-12-12.md).

## What changed

No P0 was found: the November work (roadmap batches A–E, playback start-up phases 1–5 and 7) had already removed the large start-up, first-audio and memory problems. Three P1 and four P2 items were fixed. None removes a feature, the glass or an animation, and none touches the audio path.

| Item | Problem | Fix | Where |
|---|---|---|---|
| P1-1 | The shipped Baseline Profile was from 23 November: rules for the deleted `HomeFeed`/`InlineQueue`, none for the new Home, Queue, Living backdrop or animated covers. Riff is sideloaded, so no cloud profile fills the gap. | Regenerated on the emulator and added to the phone-collected rules (73,185 → 94,058). First the benchmark journeys had to be fixed: they waited for Home's "Speed dial" heading, which 0.46.0 item 7 removed, so every benchmark and the generator stopped at "did not reach Home". | [baseline-prof.txt](../app/src/main/generated/baselineProfiles/baseline-prof.txt), [Journeys.kt:29](../benchmark/src/main/java/com/musicglass/personal/benchmark/Journeys.kt) (`7e7697b1`) |
| P1-2 | Nothing answered Android's memory-pressure callbacks. | `onTrimMemory` (main process only) drops re-fetchable page caches (feeds, collections, search), the player backdrop cache and the artwork colour samples at RUNNING_LOW, RUNNING_CRITICAL and BACKGROUND or above. Pages on screen stay; no revision bump, so nothing re-renders. | [ProcessMemory.kt:43](../app/src/main/java/com/musicglass/personal/ProcessMemory.kt), [Strings.kt:60](../app/src/main/java/com/musicglass/personal/Strings.kt), [PageMemoryCache.kt:35](../app/src/main/java/com/musicglass/personal/PageMemoryCache.kt) |
| P1-3 | Search's one-kind "see all" grid was a single list item holding every tile. | One lazy item per row, keyed, with content types; same layout. | [SearchPage.kt:324](../app/src/main/java/com/musicglass/personal/SearchPage.kt) |
| P2-1 | The first frames read 8 preference files; the first read parses the XML on the main thread. | Parsed on a background thread while the activity is still being created. | [ProcessMemory.kt:18](../app/src/main/java/com/musicglass/personal/ProcessMemory.kt), [Strings.kt:55](../app/src/main/java/com/musicglass/personal/Strings.kt) |
| P2-2 | The Living backdrop steps at about 30 fps, but its loop woke on every display frame (4 times per step at 120 Hz). | Sleeps between steps; same motion and speed. | [LivingBackdrop.kt:44](../app/src/main/java/com/musicglass/personal/LivingBackdrop.kt) |
| P2-3 | The still cover under an animated cover stayed composed and recomposed every fade frame. | Removed once the video is fully shown; the fade moved to the layer phase. | [AnimatedArtworkPlayer.kt:200](../app/src/main/java/com/musicglass/personal/AnimatedArtworkPlayer.kt) |
| P2-4 | Lyrics, waveform peaks and the HTTP calls client each had their own connection pool and threads. | They share the artwork client's pool and dispatcher, and keep their own timeouts. | [LyricsRepository.kt:60](../app/src/main/java/com/musicglass/personal/LyricsRepository.kt), [ReplayPeaks.kt:29](../app/src/main/java/com/musicglass/personal/ReplayPeaks.kt), [AppContainer.kt:123](../app/src/main/java/com/musicglass/personal/AppContainer.kt) |

New tests: `ProcessMemoryTest`, plus new cases in `PageMemoryCacheTest`, `LivingBackdropTest` and `SearchPageTest`. `PlayerConfigBoundaryTest` was updated for the two new lines in `RiffApplication`.

## Expected impact (not measured)

- **Start-up and first visits:** the new Home, Queue, player background and covers are compiled from first install instead of after days of idle dexopt. On 23 November the profile was worth cold start p95 1,964 ms against 2,202 ms, and Home-scroll missed frames 12.5 % against 20.8 %; 0.50.0's new screens were outside it until now. The preference warm-up takes a few file reads off the first frame.
- **Smoothness:** fewer wake-ups for the Living backdrop (to about a quarter at 120 Hz) and no hidden cover redrawn during fades; Search "see all" builds only visible rows.
- **Memory and background survival:** under pressure Riff now gives back page and picture caches, so Android is less likely to kill it in the background.
- **Battery and network:** fewer idle wake-ups, and one connection pool instead of four.

There are no device numbers: emulator timings are not evidence, and the phone was not used at night.

## Checks

| Step | Result | Evidence |
|---|---|---|
| 1. Unit tests, release lint, debug builds (both editions) | First run: Riff 1 failure and Riff+ 2, all fixed or explained. `PlayerConfigBoundaryTest` pinned `onCreate`'s lines and was updated (`a8ea4736`); `PrivacyDataScreenTest` failed once in Riff+ only and passed 21/21 alone. Lint and assemble passed. The candidate build reran both suites cleanly (below). | scratchpad `step1.log` |
| 2. `verify.py --lane pr` | **PASS_LOCAL**, all 9 gates, both editions. The first run was cut off by the laptop restart (03:05) with every finished gate passing. | `artifacts/quality/lanes/pr-20261212T012850Z` |
| 3. Emulator lane, Riff (API 36) | **PASS_LOCAL** 81/81 on the rerun. The first run failed only `CrossfadeFixtureDeviceTest#selectingAnotherSongDuringABlendEndsIt`; unchanged rc3 source failed it 2/5 alone on the same emulator, so it is an existing emulator flake. | `emulator-20261212T033714Z` (first run `emulator-20261212T023948Z`) |
| 3. Emulator lane, Riff+ (API 36) | **PASS_LOCAL** 81/81 | `emulator-20261212T034914Z` |
| 3. Benchmark lane | Not run: phone only, and the phone was not used. The journeys it needs are fixed now. | — |
| 4. RC4 | `build-release-candidate.ps1 -Toolchain … -OutDir artifacts\release\0.50.0-rc4 -Offline` in a clean worktree of `270cb71a`: Riff 2,404 and Riff+ 2,593 tests, 0 failures; release lint, content checks and licence audits pass; both APKs carry the pinned certificate. | `artifacts/release/0.50.0-rc4/` |

## RC4

Both APKs are `com.musicglass.personal`, 0.50.0 (39), and both are signed with certificate SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`.

| File | Size | SHA-256 |
|---|---:|---|
| `artifacts/release/0.50.0-rc4/riff-0.50.0.apk` | 12.7 MiB (13,304,038 B), under the 30 MiB ceiling | `ab891bcaaf250e092dd53f387544826094fee72451a67c3beeeb3616a365b0cc` |
| `artifacts/release/0.50.0-rc4/riff-plus-0.50.0.apk` | 130.7 MiB (137,045,751 B) | `eab17f001cc9f2476c9a95d2b92ef90bc8cf9f30a3e6da797b18017c0f2f4280` |

Riff's byte count equals rc3's because of the APK's alignment padding. The contents differ: the new profile (18,008 B against 17,685), classes.dex and the hashes. `SHA256SUMS.txt`, the mappings, dependency graphs and licence audits are in the same folder. rc4 is recorded in the release notes, CHANGELOG, CLAUDE.md and the review-fixes plan (`b29a259a`).

## Not done, and why

- **Riff+ ONNX sessions** (`BeatModel`, `YamnetAudioModel`) stay loaded for the life of the process. Freeing them safely needs a guard against freeing a session mid-run (a native crash) and a phone test of Automix and Similar songs under memory pressure.
- **Profile journeys for Search, Radio, Podcasts, the Library field and Toybox:** these need fixture feeds for those pages. `SearchPageKt` still has 0 rules.
- **API 31 lanes and the 0.45.0 → rc4 upgrade trial** were not rerun. rc4 changes no manifest, packaging or stored data format; rc3's upgrade trial stands.
- **Search recomputes `shown`/`quickKeys` per keystroke:** small, left alone.

## For the owner

1. Try rc4 on the phone, then run `verify.py --lane benchmark --allow-install --serial <phone> --tier R` and compare with the 23 November table in `docs/quality/performance.md`.
2. Decide whether rc4 replaces rc3 as the 0.50.0 candidate. Publishing, the tag and pushing are yours.
3. Optional: rebuild the Plus Baseline Profile on the phone, and decide on the Riff+ ONNX release work above.

Environment notes: the offline Gradle cache lacked the okio 3.17.0 metadata the benchmark module needs, so one online resolve fetched it. The software-GPU emulator crashed qemu on the benchmark build, so profile collection used `-gpu host`; the lanes used the default renderer.
