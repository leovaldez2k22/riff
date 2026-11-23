# Dead-code and redundancy audit (11 November 2026)

Read-only audit of the Riff repository at `caef2e9` (branch `android-11`). **Nothing was deleted or changed**; this file is the only addition.

## Scope and method

- **Stack:** Android, Kotlin + Compose, Media3; Gradle (AGP 9.4.1), one `:app` module with `riff`/`plus` flavours, plus `:benchmark`.
- **Entry points accounted for:** every `AndroidManifest.xml` (activities, 24 Riff+ launcher `activity-alias`es, services, receivers, widgets, providers), `Edition` seams in `src/riff` / `src/plus`, the `debug`/`stress`/`preview`/`verification`/`benchmarkFeed` source sets wired in `app/build.gradle.kts`, JUnit/instrumentation/Macrobenchmark classes, ProGuard keep rules, Python/PowerShell scripts called from CI or `verify.py`.
- **Dynamic references checked:** `getIdentifier` (one use, in a test, for `launcher_tile_*` colours), reflection-style class names in `LauncherIcons.kt`, `DefaultMediaSourceFactory`'s reflective loading of the HLS module, manifest-merged initialisers (profileinstaller), Python `sys.path` imports between scripts.
- **Excluded:** `build/`, `.gradle/`, `.kotlin/`, `.toolchain/`, `artifacts/` (all git-ignored), and `app/src/main/generated/baselineProfiles` (generated).
- **How:** token-level reference counts over all 1,050 tracked files, split into production vs. test source sets; `R.x.y` / `@x/y` scan for resources; identical-body detection for functions; manual `git grep` confirmation of every item listed below.

**What came back clean:** no `*.bak`, `*.old`, `*-copy`, `temp.*` or empty tracked files; no unreferenced drawables, mipmaps, layouts, XML, raw or font files; every manifest component and ProGuard keep target exists; no duplicate lockfiles or competing tool configs (no detekt/ktlint/spotless alongside each other).

---

## 🟢 Safe to delete (high confidence)

| # | Path | Category | Evidence | Action |
|---|---|---|---|---|
| G1 | [SignInDesign.kt:175](../app/src/main/java/com/musicglass/personal/SignInDesign.kt#L175) `SIGN_IN_STOP_SHEET_IN_MS` | Orphaned constant | Declared once; zero references in any source set, test or script | Delete the line |
| G2 | [StatusBarTone.kt:87](../app/src/main/java/com/musicglass/personal/StatusBarTone.kt#L87) `STATUS_PRIORITY_SHEET` | Orphaned constant | Zero references; no `priority = 3` literal either, so no sheet currently requests the status bar | Delete, and drop "sheets 3" from the KDoc at line 90 |
| G3 | [EditionStats.kt:52](../app/src/main/java/com/musicglass/personal/EditionStats.kt#L52) `songBackgroundOption()`, [:58](../app/src/main/java/com/musicglass/personal/EditionStats.kt#L58) `visualizerOption()` | Orphaned functions | Zero references anywhere; leftovers from the menu clean-up of 9 Nov (their sibling `singOption` is still used) | Delete both |
| G4 | [DesignTokens.kt:311-312](../app/src/main/java/com/musicglass/personal/DesignTokens.kt#L311) `eqBar`, `eqHeight` | Orphaned tokens | Zero references | Delete |
| G5 | [DesignTokens.kt:385-386](../app/src/main/java/com/musicglass/personal/DesignTokens.kt#L385) `RiffType.screenTitle`, `screenTitleLine` | Orphaned tokens | Zero references | Delete |
| G6 | `app/src/main/res/values/strings.xml`: `amplify_riff_playback_up_to_300`, `blend_the_end_of_each_song_into`, `credits`, `crossfade`, `open_links_in_riff_detail`, `blur_other_lyric_lines_detail`, `see_all_x`, `calm_transitions_detail`, `added_to_saved_on_this_phone`, `removed_from_saved_on_this_phone`, `turns_down_louder_songs_from_youtube_music`, `up_next_x`, `settings_group_open`, `settings_group_closed`, `summary_frosted_glass_on`, `summary_frosted_glass_off`, `summary_smart_downloads_off`, `summary_updates`, `suggestions`, `skip_end_silence_detail`, `skip_all_silence_detail`, `blend_automix` (22) | Unused resources | No `R.string.x` or `@string/x` in any source set, test or XML; no `getIdentifier` lookup of strings. Same-named words elsewhere (`credits`, `crossfade`, `suggestions`) are prefs keys / identifiers, not the string | Delete the 22 entries. Resource shrinking already strips them from the APK, so the gain is source hygiene, not size |
| G7 | `app/src/plus/res/values/edition.xml`: `show_stats_for_nerds_detail` | Unused resource | As G6 | Delete |
| G8 | `app/src/release/generated/baselineProfiles/` (empty dirs, untracked) | Stale directory | The profile now lives in `app/src/main/generated/` (`mergeIntoMain = true`) | Delete the folder. Also fix the stale comment at `app/build.gradle.kts` ("kept as source under src/release/generated") |
| G9 | `Riff/.toolchain/avd/riff-glass-{31,33,36}.avd/netsim.ini` (untracked) | Stray copy | A nested `Riff/` holding only three one-line emulator `netsim.ini` files, created by a run with the wrong working directory; the real AVDs are in `.toolchain/avd` | Delete `Riff/` |
| G10 | `tmp/pdfs/` (empty, untracked), `.commandcode/` (empty, untracked) | Empty directories | Nothing inside; nothing refers to them | Delete |

---

## 🟡 Consolidate / refactor (medium confidence)

### Production code that only tests call

These are `internal` functions whose production caller was replaced by other code, yet their tests still pass. They give false coverage: the tested rule is not the one the app runs.

| # | Path | Category | Evidence | Action |
|---|---|---|---|---|
| Y1 | [OfficialVideoPolicy.kt](../app/src/main/java/com/musicglass/personal/OfficialVideoPolicy.kt) (whole file) + `OfficialVideoPolicyTest.kt` | Orphaned file | `officialVideoMatches` is called only by its test (10 refs); no production code matches official videos by title | Delete both files, **or** confirm the official-video feature should come back and wire it in |
| Y2 | [PlaylistEditing.kt:17](../app/src/main/java/com/musicglass/personal/PlaylistEditing.kt#L17) `playlistEditAccepted` | Duplicate logic | Same `error == null && status == "STATUS_SUCCEEDED"` rule exists at [ProviderContracts.kt:169-175](../app/src/main/java/com/musicglass/personal/ProviderContracts.kt#L169) (used) and again inline at [PlaylistSortRequest.kt:42](../app/src/main/java/com/musicglass/personal/PlaylistSortRequest.kt#L42) | Keep `ProviderContracts`' `MutationOutcome`; make `PlaylistSortRequest` use it; delete `playlistEditAccepted` and repoint its assertions in `FeaturePolicyTest`/`ProviderFixtureTest` at the contract |
| Y3 | [RiffWidgets.kt:39](../app/src/main/java/com/musicglass/personal/RiffWidgets.kt#L39) `widgetCommandAllowed` | Duplicate logic | The allow-list is tested, but [MusicPlaybackService.kt:500](../app/src/main/java/com/musicglass/personal/MusicPlaybackService.kt#L500) dispatches widget commands with its own `when`, never calling it | Either call it at the top of the service's handler (preferred: makes the test meaningful) or delete it |
| Y4 | [SabrRecoveryPolicy.kt:11](../app/src/main/java/com/musicglass/personal/SabrRecoveryPolicy.kt#L11) `sabrAttestationRetryId` | Superseded logic | Production attestation recovery is [PlaybackRecovery.kt:54](../app/src/main/java/com/musicglass/personal/PlaybackRecovery.kt#L54) / [:160](../app/src/main/java/com/musicglass/personal/PlaybackRecovery.kt#L160) (`RecoveryClass.AttestationExpired`). `SabrFaultInjection` in the same file **is** used (stress build) | Delete the function and `SabrRecoveryPolicyTest`'s cases for it; move their scenarios to `PlaybackRecovery` tests if not already covered |
| Y5 | [MusicCachePolicy.kt:16](../app/src/main/java/com/musicglass/personal/MusicCachePolicy.kt#L16) `downloadFits` | Superseded logic | Production uses [NetworkStoragePolicy.kt:42](../app/src/main/java/com/musicglass/personal/NetworkStoragePolicy.kt#L42) (same reserve rule) since the Q09 download rework | Delete; move `MusicCachePolicyTest`'s overflow cases (lines 27-45) to `NetworkStoragePolicy` |
| Y6 | [DataSaverSettings.kt:26](../app/src/main/java/com/musicglass/personal/DataSaverSettings.kt#L26) `updateSongQuality` | Superseded setter | Feature 17 split quality into Wi-Fi/mobile values; only `DataSaverTest` still calls the single setter | Delete, or keep as test-only migration seed and say so in KDoc |
| Y7 | [AccountSession.kt:41](../app/src/main/java/com/musicglass/personal/AccountSession.kt#L41) `saveUnavailableNotice` | Test-only helper | Callers use `VERIFY_TO_SAVE_NOTICE` directly ([DownloadsScreen.kt:43](../app/src/main/java/com/musicglass/personal/DownloadsScreen.kt#L43), [:100](../app/src/main/java/com/musicglass/personal/DownloadsScreen.kt#L100), [EarlierDataScreen.kt:125](../app/src/main/java/com/musicglass/personal/EarlierDataScreen.kt#L125)), which is correct there because `OfflineMusicStore.canSave` is false only for the unverified scope; the guest branch is never reached | Delete with its two assertions in `AccountSessionTest`, or use it if a guest path is added later |
| Y8 | [BeatTracker.kt:201](../app/src/main/java/com/musicglass/personal/BeatTracker.kt#L201) `tempoGap` | Test-only helper | Used only by `BeatTrackerTest`; likely groundwork for Automix stage 3 (still gated) | Keep until stage 3 is decided; then use or delete |
| Y9 | [ListeningHistory.kt:18](../app/src/main/java/com/musicglass/personal/ListeningHistory.kt#L18) `encodeHistoryEntry` | Test fixture in production | History is in SQLite now ([LibraryState.kt:202](../app/src/main/java/com/musicglass/personal/LibraryState.kt#L202)); the JSON-line encoder only builds legacy fixtures in 4 tests | Move to `app/src/testSupport` (shared by unit and device tests); keep `decodeHistoryEntry` in main for `LegacyStateMigration` |
| Y10 | `GlassMotion.sheetMs`, `RiffContrast.scrimForText` / `scrimForControl`, `STATUS_PRIORITY_HEADER` | Test-only tokens | Asserted in tests (`GlassMotionTest`, `ContrastTest`) but read by no UI code; `PlayerFixesTest:95` even asserts the player must *not* use `scrimForControl` | Low value either way: delete with their assertions, or keep as documented design constants |

### Duplicated code in production

| # | Paths | Evidence | Keep / merge |
|---|---|---|---|
| Y11 | [GlassSegmented.kt:69-80, 138](../app/src/main/java/com/musicglass/personal/GlassSegmented.kt#L69) and [ShellChrome.kt:140-150, 194](../app/src/main/java/com/musicglass/personal/ShellChrome.kt#L140) | Identical `animate()` frame loop (273 chars) and `frame()` RTL mirroring around `TabLensMotion` | Extract a `rememberTabLensDriver(lens)` in `NavigationLens.kt` returning `animate`/`frame`. **But** the owner decided on 11 Nov that Kyant glass replaces these surfaces in 0.40.0; if that removes the custom lens, skip the refactor and let the migration delete both copies |
| Y12 | 22 `getSharedPreferences("music_collections", …)` calls across 11 files (`LocalCollections.kt` ×7, `ListeningHistory.kt` ×3, `EncoreRecap.kt` and `EncoreWeekly.kt` with identical private `prefs()` …) | One store opened by hand everywhere; a typo would silently fork data | Add one `internal fun musicCollectionsPrefs(context)` (e.g. in `LocalCollections.kt`) and replace the 22 sites |
| Y13 | [NeverPlay.kt:72](../app/src/main/java/com/musicglass/personal/NeverPlay.kt#L72) and [PlaylistImport.kt:312](../app/src/main/java/com/musicglass/personal/PlaylistImport.kt#L312) | Identical `owners()` + `key(scope)` pair over a prefix-keyed prefs file | Small shared `ScopedPrefsStore(prefs, prefix)` helper; low priority |
| Y14 | `LinkedHashMap(…, true) { removeEldestEntry = size > N }` written out 9 times (`ArtworkColor`, `AudioTransitionCoordinator` ×5, `LyricsRepository`, `ProviderCatalogRepository`, `ReplayPeaks`) | Same LRU boilerplate | One `internal fun <K,V> lruMap(max: Int)` in a util file; mechanical |
| Y15 | ~10 inline `MessageDigest.getInstance("SHA-256")…joinToString("%02x")` (`AccountSession`, `LegacyStateMigration` ×2, `MoodPhotos`, `OfflineMusicStore`, `SignInFlow`, `UpdateInstaller` ×2, `Sing`, `SongBackground`, `LyricsRepository`) | `AccountSession` already has a private `sha256Hex` | Make `sha256Hex` internal and reuse it. **Do not** change output encoding of keys already on disk (file names, cache keys) — verify each call produces the same string before swapping |
| Y16 | [SilenceWatch.kt:71](../app/src/main/java/com/musicglass/personal/SilenceWatch.kt#L71) and [Sing.kt:344](../app/src/plus/java/com/musicglass/personal/Sing.kt#L344) | Identical `onConfigure` (16-bit PCM check) in two `AudioProcessor`s | Optional small base helper; fine to leave |
| Y17 | [CatalogScreens.kt:223, 263, 303](../app/src/main/java/com/musicglass/personal/CatalogScreens.kt#L223), [ArtistShelfScreen.kt:80](../app/src/main/java/com/musicglass/personal/ArtistShelfScreen.kt#L80) | Same local `open()` lambda four times | One private helper in `CatalogScreens.kt` |

### Dependencies

| # | Item | Evidence | Action |
|---|---|---|---|
| Y18 | `libs.compose.tooling.preview` (`implementation`) and `libs.compose.tooling` (`debugImplementation`) in `app/build.gradle.kts` | Zero `@Preview` and zero `androidx.compose.ui.tooling` imports in any source set | Remove both if nobody uses Android Studio previews / Layout Inspector parameter display; otherwise move `tooling-preview` to `debugImplementation` |

### Repository content

| # | Path | Evidence | Action |
|---|---|---|---|
| Y19 | `output/pdf/Riff Windows Production Completion Plan - 2026-11-02.pdf` + `.validation.json` | Committed in `e5dee1b`, although `handoff-android-11-2026-11-06.md` and `handoff-feature-plans-2026-11-07.md` call `output/` the owner's untracked Windows-port work. The JSON holds absolute local paths including a Downloads path | Owner's call: `git rm --cached -r output/` and add it to `.gitignore`, or keep deliberately |
| Y20 | `research_notes/` (6 Markdown files) | Same commit, same handoff notes ("not ours, leave alone") | As Y19 |
| Y21 | `docs/images/riff-plus-icon-studies.png` | Referenced by no document or code | Link it from the Riff+ icon section of a doc, or delete |

---

## 🔴 Needs manual verification (low confidence)

| # | Path | Why it looks unused | Why it may not be | Recommendation |
|---|---|---|---|---|
| R1 | `libs.media3.exoplayer.hls` | No `hls` import anywhere | `DefaultMediaSourceFactory` loads `HlsMediaSource` by reflection when a URL is HLS; live radio uses YouTube HLS (`docs/app-revamp-rc10.md`). Removing it would break radio at run time with no compile error | **Keep.** Add a comment in `app/build.gradle.kts` saying it is loaded reflectively |
| R2 | `libs.profileinstaller` | No imports | Its `ProfileInstallerInitializer` is merged into the manifest; it installs the Baseline Profile | **Keep** |
| R3 | `includeGroup("com.github.MetrolistGroup.quackjs")` in `settings.gradle.kts` | No direct dependency | Transitive dependency of innertubex, pinned in `verification-metadata.xml` | **Keep** |
| R4 | [ProviderCatalogRepository.kt:55](../app/src/main/java/com/musicglass/personal/ProviderCatalogRepository.kt#L55) `retiredSnapshots` | Private val never read | Its initialiser deletes the old `feed-snapshots` folder on upgrade; it is a migration, not dead | Keep while upgrades from pre-snapshot-removal versions are supported; replace the unused `val` with a plain `init {}` launch for clarity |
| R5 | [AndroidTokenRuntime.kt:22](../app/src/main/java/com/musicglass/personal/AndroidTokenRuntime.kt#L22) `viewForTest` | Production never reads it | Deliberate test hook (`TokenRendererTest`) | Keep |
| R6 | `benchmark/src/main/.../*Benchmark.kt`, `JourneyCheck`, `MemoryCheck`, `MainThreadAudit` | Never referenced by name | Instrumentation tests run by the benchmark/device lanes and `:app:generateReleaseBaselineProfile` | Keep |
| R7 | `scripts/automix/export_onnx.py`, `scripts/automix/mark_windows_onnx.py` | Referenced by no script, CI step or doc | PC-only research tools behind the Beat This! small0 ONNX numbers in `automix-stage4-groundwork-2026-10-30.md`; Automix stage 3 is still open | Keep for reproducibility; add a line naming them in that doc or `scripts/automix/` README |
| R8 | `scripts/quality/audit_fixture_packaging.py` | Referenced nowhere | Q02 tool proving decoder fixtures stay in the instrumentation APK; may be run by hand | Ask the owner; delete if Q02 evidence is final |
| R9 | `scripts/stress/restore-app-data.sh` | Only named in the execution ledger | Restores from a hard-coded `artifacts/stress/app-data-backup-2026-10-02.tar`; useful only if that backup still exists | Check the tar exists; if not, delete or parametrise the path |
| R10 | `desktop/`, `desktop-data/` (untracked, only `build/` inside), `.claude/worktrees/desktop` | Only build output remains in the repo copies | The Windows port appears to have moved to the `desktop` worktree; the cleanup list (6 Nov) calls these "uncommitted Windows port work" | Confirm the port's source is safe in the worktree, then delete the two `build/`-only folders |
| R11 | Historical root docs: `MUSIC_APP_IMPLEMENTATION_PLAN.md`, `YTMUSIC_INTEGRATION_AGENT_GUIDE.md`, and the dated `docs/app-revamp-rc*.md`, `phase-*-review.md`, `release-notes-0.9.0-rc*.md` | Superseded | Marked "Historical record" and indexed in `docs/README.md` as earlier plans; cited by the execution ledger | Keep (deliberate record); if the root is to be tidied, move the two root files into `docs/` and update links |

---

## Suggested order if you act on this

1. **G1–G10** in one commit (no behaviour change; run `assembleRiffDebug`, `assemblePlusDebug` and the unit tests).
2. **Y1–Y7** next, one commit each, because each touches a test (Y3 changes behaviour slightly if the allow-list is wired in).
3. **Y12, Y14, Y15** as mechanical refactors; **Y11** only after the Kyant migration plan says whether the custom lens survives.
4. **Y18–Y21** and the 🔴 items need an owner decision first.

Before calling any of it done: `python scripts/quality/verify.py --lane pr`.
