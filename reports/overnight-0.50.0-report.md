# Riff 0.50.0 Overnight Run — Morning Report (6 December 2026)

**Branch:** `phone-0.46.0` (phone-only release `0.50.0`, version code `39`).  
**RC Branch:** `phone-0.50.0-rc1` at `028cf048` (local only — nothing pushed, merged to `main`, tagged, drafted on GitHub, or published; owner's physical phone, `com.musicglass.personal`, real YouTube Music account, desktop `0.45.0`, and owner's uncommitted files untouched).  
**Owner's three 5 Dec decisions honoured without change:** SF Pro Display fonts (`app/src/main/res/font/sf_pro_display_*.otf`) kept; Animated covers kept **on** by default (`18a800fb`, Apple Music & TIDAL, 04:00 daily cache clear `f9c2e208`, Living backdrop off, Wi-Fi-only off); 480p mobile video limit stays removed (`9af08b35`, 1080p default everywhere, documented in `review-fixes-plan`).

---

## 1. What Was Done (Commits on `phone-0.46.0`, Oldest → Newest)

| Commit | Step | Scope & What Changed |
|---|---|---|
| `436f267a` | Step 1 | `PageParts.kt`: enforced `48.dp` minimum touch width on `ChoiceChip` so `"All"` in signed-out Library does not overlap `"Playlists on this phone"`. Fixed `AccessibilitySweepTest.librarySignedOut` & `AccessibilitySweepLargeWindowTest.librarySignedOut` on both editions. |
| `1a2e91be` | Step 1 | `NowPlaying.kt`: gated `panelPlaying` on `interactiveNow` inside `NowPlayingPanel` so non-interactive morph drag causes zero per-frame host state reads. Fixed `PlayerFixesTest.draggingTheMorphMovesTheCopiesWithoutRecomposingTheHost` on both editions. |
| `69464188` | Step 1 | `ScreenBaselineTest`: visually inspected all 9 changed images (all caused by SF Pro Display `d0e363b9` and compact Search rows `2c9ebaf5`/`4eff5783`, zero clipping or overlap), recorded updated goldens in one commit, and saved 9 old-beside-new comparison PNGs in `output/baselines-0.50.0/`. |
| `f9f381d9` | Step 1 | `FullScreenPlayer.kt`: added `commitOverlay` using `Snapshot.withMutableSnapshot` for overlay visibility, wake-lock tick, and lock updates so callback writes flush synchronously even when a prior non-Compose Robolectric teardown (`AccountScopeProviderTest`) leaves `AndroidUiDispatcher.Main` wedged. Fixed both `FullScreenPlayerTest` failures in the full suite (`controlsAutoHideAfterThreeSecondsOfPlayingAndReappearOnTap` and `lockHidesControlsAndRequiresHoldToUnlock`). |
| `6052a7bd` | Step 2 | `ToyboxAudio.kt`: annotated `ExoToyboxAudioEngine.play` with `@OptIn(UnstableApi::class)` after the initial `pr` lane reported 4 `UnsafeOptInUsageError` lint errors. |
| `028cf048` | Step 3 | Updated `docs/release-notes-0.50.0.md` (removed reverted Home cover-colour claim, added review fixes, Animated covers, Living Backdrop, SF Pro Display, 1080p video), `CHANGELOG.md`, `docs/review-fixes-plan-0.46.0-2026-12-05.md`, `docs/implementation-plan-0.46.0-2026-12-04.md`, and `docs/animated-artwork-plan.md` (including `6.4` face-crop removal `b3af9e32`, the owner's 3 decisions, and Step 1–2 results). **RC branch `phone-0.50.0-rc1` points here.** |
| `cd20902b` | Step 4 | `docs/release-notes-0.50.0.md`: filled in the signed `0.50.0-rc1` Candidate table (`028cf048`, branch `phone-0.50.0-rc1`, exact APK sizes, and SHA-256 digests). |
| *(next commit)* | Step 5 | Added and committed this morning report at `reports/overnight-0.50.0-report.md`. |

---

## 2. Verification Summary (All Checks, Pass / Fail & Exact Numbers)

### Unit Suites & PR Lane
| Check | Scope / Revision | Result | Details |
|---|---|---|---|
| `testRiffDebugUnitTest` (standalone) | `f9f381d9` | **PASS** | `317` files, `2,374` tests, `0` failures, `0` errors, `0` skipped. |
| `testPlusDebugUnitTest` (standalone) | `f9f381d9` | **PASS** | `364` files, `2,567` tests, `0` failures, `0` errors, `0` skipped. |
| `python -u scripts/quality/verify.py --lane pr` | `6052a7bd` (`artifacts/quality/lanes/pr-20261205T205726Z`) | **PASS_LOCAL** | All 9 gates **PASS** on both editions: `script-tests`, `static`, `build`, `artifactIdentity`, `jvm` (`2,374` Riff / `2,567` Plus), `lint`, `release-content`, `apk`, `solver-seam`. *(First PR run failed only on `ToyboxAudio` opt-in lint, fixed in `6052a7bd`.)* |
| Focused Step 1 regressions | `436f267a`–`f9f381d9` | **PASS** | `AccessibilitySweepTest.librarySignedOut`, `AccessibilitySweepLargeWindowTest.librarySignedOut`, `PlayerFixesTest.draggingTheMorphMovesTheCopiesWithoutRecomposingTheHost`, `AccessibilitySemanticsTest` (12) → `AccountScopeProviderTest` (6) → `FullScreenPlayerTest` (7), and `ScreenBaselineTest` (non-record) on both editions. |
| `python scripts/quality/static_checks.py` | `028cf048`, `cd20902b` | **PASS** | `431` files, `72` reviewed sites, `409` raw measures in `32` screen files, `0` findings. |

### Toybox Checks
| Check | Scope | Result | Details |
|---|---|---|---|
| `node scripts/quality/test_toybox.mjs` | `assets/toybox` | **PASS** | Tap-to-advance verified across all `212` scenes + Share asset readiness gate + hold-to-pause. |
| `python -u scripts/toybox/check_scenes.py` | all sizes (`9:20`, `360x640`, tablet, wide) | **PASS** | `188` scenes run across all 4 sizes, `0` BAD, exit `0`. |

### Emulator Instrumentation Lanes (at `6052a7bd`, Gradle daemons stopped after each)
| Edition / API | AVD | Result | Details |
|---|---|---|---|
| Riff — API 31 (Android 12) | `riff-glass-31` | **PASS_LOCAL** | `80/80` tests (`artifacts/quality/lanes/emulator-20261205T230355Z`). |
| Riff — API 36 (Android 16) | `riff-glass-36` | **PASS_LOCAL** | `81/81` tests (`artifacts/quality/lanes/emulator-20261205T233337Z`, auto/SwiftShader GPU; `-gpu host` broke headless `takeScreenshot()`). |
| Plus — API 36 (Android 16) | `riff-glass-36` | **PASS_LOCAL** | `81/81` tests (`artifacts/quality/lanes/emulator-20261205T234853Z`). |
| Riff — API 30 (Android 11) | `riff-glass-30` | **FAIL (flaky)** | `67/68` (`artifacts/quality/lanes/emulator-20261205T215013Z`): `SeekTimingDeviceTest#aDownloadedSongPlaysAgainAtOnceAfterEverySeek` failed `[503, 633, 502, 457, 301, 488, 656]` ms (median `502` vs `500 ms`). Standalone 3× runs on fresh API 30: **Run 1** `stored` PASS `[550, 414, 587, 475, 315, 485, 474]`, `repacked` FAIL `[433, 512, 453, 643, 218, 562, 502]`; **Run 2** `stored` FAIL `[536, 713, 618, 576, 427, 542, 768]`, `repacked` PASS `[419, 544, 466, 590, 202, 448, 593]`; **Run 3** `stored` PASS `[527, 479, 559, 481, 182, 547, 445]`, `repacked` FAIL `[643, 518, 567, 556, 234, 591, 440]`. `moving` stayed `< 1,000 ms` across all 3 runs (`[182..889] ms`). Matches shipped `0.45.0` API 30 emulator behavior. |
| Plus — API 30 (Android 11) | `riff-glass-30` | **FAIL (flaky)** | `67/68` (`artifacts/quality/lanes/emulator-20261205T221531Z`): same `SeekTimingDeviceTest#aDownloadedSongPlaysAgainAtOnceAfterEverySeek` `[564, 416, 467, 541, 280, 569, 558]` ms (median `541` vs `500 ms`). |

### Release Candidate Build, Signing, Upgrade & Size Check
| Check | Result | Details |
|---|---|---|
| Clean worktree RC build (`build-release-candidate.ps1 -Offline`, `028cf048`) | **PASS_LOCAL** | Built both release APKs (`C:\Volume D\Riff-0.50.0-rc1`, worktree removed afterwards). Included `--rerun-tasks` of `testRiffDebugUnitTest` (`317` files, `2,374` tests, 0 fail), `testPlusDebugUnitTest` (`364` files, `2,567` tests, 0 fail), `lintRiffRelease`, `lintPlusRelease`, `check_release_content.py`, `audit_dependency_licenses.py` (`257` / `267` deps), and `collect_results.py`. |
| Certificate & Badging (`apksigner verify`, `aapt2 dump badging`) | **PASS** | Both `0.50.0-rc1` APKs report `com.musicglass.personal`, `versionCode='39'`, `versionName='0.50.0'`, `minSdkVersion:'30'`, v2 signature with pinned SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798` (`CN=Riff, OU=Personal Build`) — identical to `0.45.0-rc3`. |
| In-place upgrade `0.45.0 -> 0.50.0` (`riff-glass-31`) | **PASS** (with notes) | **Data & defaults (`6052a7bd` build over `0.45.0`):** `EditionSwitchProbe` verified `preferences`, `history`, `totals`, `hourly`, `download` (`pinned=1`, `audio.media`, `ready`), `queue`, `analysis`, `widgetId=11` & `widgetRenderedFixture=true` preserved across `0.45.0 Riff → 0.50.0 Riff → 0.50.0 Plus`; Settings UI inspection on upgraded `0.50.0` confirmed `Living player background` **off**, `Animated covers` **on**, `Animated covers on Wi-Fi only` **off**, `Video quality` **1080p**. `SpeedDialPins.kt` is byte-for-byte unchanged since `0.45.0` (`75da2a91`). **Signed `0.50.0-rc1` APKs over `0.45.0-rc3` (`install -r`):** both `riff-0.45.0.apk → riff-0.50.0.apk` and `riff-plus-0.45.0.apk → riff-plus-0.50.0.apk` updated in place preserving `firstInstallTime`, upgrading `38 (0.45.0) → 39 (0.50.0)`, matching on-device `base.apk` SHA-256 digests, and launching Riff `MainActivity` cleanly (`1,837 ms`, pid `3058`). *(Plus release APKs for both `0.45.0` and `0.50.0` carry `arm64-v8a` native libs only and segfault on `x86_64` API 31 emulator launch under `libndk_translation`; see Open items.)* |
| APK Size vs Phase 0 (`10.40 MiB` Riff / `128.83 MiB` Plus) | **PASS** (`+1.77 MiB` vs `+2 MiB` goal) | **`riff-0.50.0.apk`:** `12,764,263 B` (**`12.17 MiB`**, `+1,858,935 B` / `+1.77 MiB` vs `0.45.0`'s `10,905,328 B`, well under `30 MiB` cap). Breakdown: `classes*.dex` `+1,014,912 B` (new pages, full-screen video player, Toybox, Encore, 8 widgets, Animated Covers/Living Backdrop, `PlayCountEnricher`), `res/` `+579,382 B` (4 bundled SF Pro `.otf` fonts = `487,478 B` compressed), `assets/` `+190,171 B` (Toybox JS/HTML/fonts), `resources.arsc` `+69,612 B`, `AndroidManifest.xml` `+125 B`. **`riff-plus-0.50.0.apk`:** `136,947,743 B` (**`130.60 MiB`**, `+1,858,869 B` / `+1.77 MiB` vs `0.45.0`'s `135,088,874 B`). |

---

## 3. What Is Open

1. **Visual approval of `output/baselines-0.50.0/` (`9` screenshots):** `search-results`, `search-results-large-text`, `search-empty`, `search-error`, `search-loading`, `search-offline`, `mini-playing`, `mini-paused`, `mini-paused-large-text`.
2. **Physical phone checks (not run tonight per instructions):**
   - Step 1–2 changes & new landscape full-screen player (`Go live`, chapter scrubbing, pinch fill/fit, 1080p mobile data, Listen/Watch glass pill, hold-to-pause, real covers in Wrapped).
   - Signed-in Home, Library, Search, Artist, Album/Playlist play counts, and Encore/Toybox with real listening data.
   - Speed Dial UI pin round-trip & widget interaction on launcher across an actual phone `0.45.0 -> 0.50.0` upgrade, plus `riff-plus-0.50.0.apk` startup on real ARM64 hardware (on x86_64 emulator, arm64-v8a-only release APKs of both `0.45.0` and `0.50.0` Riff+ segfault under `libndk_translation`, though debug `x86_64` Riff+ passed `81/81` on API 36).
   - Legacy Android 12 notification-cover delay repro on hardware.
3. **API 30 `SeekTimingDeviceTest` emulator flake:** Exceeds the 500 ms `ready` target intermittently on the API 30 emulator in both `0.45.0` and `0.50.0` (`[301..768] ms`; `moving < 1,000 ms`). Decide whether to keep documented as an API 30 emulator quirk or revisit the threshold later.
4. **In-app `What's new` text (`strings.xml`):** Left untouched so code/strings match the reviewed `0.50.0` build; its copy still mentions `"Each page takes its colour from the cover in front"` (reverted on Home/Search/Library in the review fixes). Update before publishing only if desired (would require rebuilding `rc2`).
5. **`EditionSwitchProbe` seed cleanup quirk on fresh RC run:** `EditionSwitchProbe.java:170` writes an `automix-analysis` v2 header while `AnalysisStore.kt:19` uses `ANALYSIS_VERSION = 5`, causing `0.45.0` startup cleanup to delete the seeded `.env` file (`ENOENT` in probe) when racing `snapshot()`. Left test harness untouched.

---

## 4. Decisions Made Tonight (Why & How to Undo)

| # | Decision & Commit | Why | How to Undo |
|---|---|---|---|
| 1 | `ChoiceChip` `48.dp` min width (`436f267a`, `PageParts.kt`) | Stopped `"All"` filter touch target from overlapping `"Playlists on this phone"` without enlarging visible pill padding. | `git revert 436f267a` |
| 2 | Gate `panelPlaying` on `interactiveNow` (`1a2e91be`, `NowPlaying.kt`) | Removed per-frame `playback.state` read inside non-interactive morph drag copy. | `git revert 1a2e91be` |
| 3 | `Snapshot.withMutableSnapshot` `commitOverlay` (`f9f381d9`, `FullScreenPlayer.kt`) | Flushed overlay state writes synchronously to Compose when prior non-Compose Robolectric teardown left `AndroidUiDispatcher.Main` trampoline wedged. | `git revert f9f381d9` |
| 4 | Record updated `ScreenBaselineTest` goldens & export comparisons (`69464188`) | Visual check confirmed all 9 diffs are solely from SF Pro Display (`d0e363b9`) and compact Search rows (`2c9ebaf5`, `4eff5783`). | `git revert 69464188` and remove `output/baselines-0.50.0/` |
| 5 | `@OptIn(UnstableApi::class)` on `ExoToyboxAudioEngine.play` (`6052a7bd`, `ToyboxAudio.kt`) | Fixed 4 release-lint `UnsafeOptInUsageError` failures without changing behavior. | `git revert 6052a7bd` |
| 6 | Boot API 31/36 emulators with `-no-snapshot -feature "-WiFiPacketStream,-Uwb"`, and API 36 without `-gpu host` | Worked around local `netsimd` gRPC proxy hang and API 36 headless `takeScreenshot()` black-frame EGL bug; no repository files altered. | N/A (emulator runtime flags only) |
| 7 | Keep `phone-0.50.0-rc1` at `028cf048` and commit filled candidate table afterwards on `phone-0.46.0` (`cd20902b`) | Preserves exact commit traceability between `phone-0.50.0-rc1` and the signed APK metadata (matching `0.45.0`'s `81ae3627` / `bbd147ea`). | `git branch -D phone-0.50.0-rc1` & `git revert cd20902b` (plus delete `artifacts/release/0.50.0-rc1/`) |
| 8 | Replace `reports/overnight-0.50.0-report.md` content for Step 5 | Existing file held the 29 Nov desktop draft report (already preserved in git history at `aec890c4`). | `git checkout aec890c4~1 -- reports/overnight-0.50.0-report.md` |

---

## 5. Artifact & File Locations

- **Signed APKs & checksums (`artifacts/release/0.50.0-rc1/`):**
  - `artifacts/release/0.50.0-rc1/riff-0.50.0.apk` (`12,764,263 B` / `12.2 MiB`, SHA-256 `e86b2050140f33a3c717ae460b64bedcbc4706a22c29c8edfebedf2590554604`)
  - `artifacts/release/0.50.0-rc1/riff-plus-0.50.0.apk` (`136,947,743 B` / `130.6 MiB`, SHA-256 `6400cb788b820654ce66ca360c6979040d11a5670bb6c3f76d8c6111d00517a2`)
  - `artifacts/release/0.50.0-rc1/SHA256SUMS.txt`
  - Accompanying R8 mappings, dependency reports, and license audit CSVs sit in the same directory.
- **Screenshot comparisons (`output/baselines-0.50.0/`):**
  - 9 side-by-side (old vs new) PNGs: `mini-paused.png`, `mini-paused-large-text.png`, `mini-playing.png`, `search-empty.png`, `search-error.png`, `search-loading.png`, `search-offline.png`, `search-results.png`, `search-results-large-text.png`.

---

## 6. Owner-Only Actions Remaining

1. **Review & approve** the 9 screenshot comparisons in `output/baselines-0.50.0/` (plus optionally test `riff-0.50.0.apk` / `riff-plus-0.50.0.apk` on your physical phone).
2. **Decide** whether to keep `What's new` copy as-is or update `strings.xml` before final release (if updated, cut `phone-0.50.0-rc2`).
3. **Push**, **merge** into `main`, and **tag** `v0.50.0`.
4. **Create the GitHub release draft** and **publish** `riff-0.50.0.apk`, `riff-plus-0.50.0.apk`, and `SHA256SUMS.txt` from `docs/release-notes-0.50.0.md`.
