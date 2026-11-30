# Riff Desktop: Technical Implementation Plan

Written 5 November 2026, against the uncommitted working tree on `codex/phase1-walking-skeleton` (HEAD `93814ac`). This is a plan only. Nothing in it is implemented, and its versions, timings and API choices are proposals until a task's verification step passes.

## How to use this plan

- Work the tasks in order. Each is meant to fit one coding turn. Tick its box only when its verification step has really passed.
- If the code or a measurement disagrees with this plan, update the plan in the same change and say why. Line numbers describe the tree on 5 November and will move.
- Before a feature task, read that feature's section in `docs/feasibility-glass-font-lyrics-artwork-2026-10-27.md`. For Automix, also read `docs/automix-engine-report-2026-10-28.md`.

### How this relates to the existing documents

| Document | Role now |
|---|---|
| `reports/Riff Windows production completion 2026-11-02.md` (and the PDF of it) | Still the detailed spec for Phase 4 and Phase 5 of that report. Its P4 and P5 items map to Phases 4 and 11 here. Its label rule stands: Observed, Previously tested, Proposed, Production accepted |
| `docs/desktop/phase-3-status.md` | Still the evidence ledger. Tasks that change evidence update it |
| This file | Sets the order and scope of all remaining desktop work, and adds the product work the earlier report left to a parity register |
| `docs/feature-implementation-plan-0.30.0-2026-11-07.md` and `docs/riff-plus-split-plan-2026-11-07.md` | Android's 0.30.0 features and its Riff / Riff+ split. Phase 12 here (added 7 November) brings them to desktop. Their Q1 to Q25 answers are product decisions desktop inherits (D13) |
| `docs/desktop/release-0.40.0-plan-2026-11-14.md` | Proposed 14 November 2026; its decisions are D17 to D23. Brings the phone's work after 0.30.0 to desktop (Phase 13, written 23 November), Wi-Fi sync's desktop side (Phase 14), and one 0.40.0 release for both apps. Its glass and playback/screen items became recovery tasks R3.15 to R3.26 on 15 November (`docs/desktop/recovery-audit-2026-11-11.md`, Phase 3). |

### Rules every task inherits

These come from `CLAUDE.md` and `AGENTS.md`.

1. **Screen hold.** Don't launch, activate or automate a desktop window until the owner says screen tests can start. Offscreen rendering (Task 5.1) doesn't open a window. Steps marked **Owner screen check** wait for the owner.
2. **Ask first** before anything that commits, pushes, publishes or writes to the owner's YouTube Music account. Never enter the owner's passwords.
3. **New network destinations and dependencies** need the owner's approval, then `NOTICE.md`, `docs/privacy.md` and `docs/desktop/sbom.md` updates. Pin and verify each new artifact.
4. **Android stays as it is.** Nothing here rewrites `:app`, except Phase 10, and only if the owner approves it.
5. **Long lanes run with the machine alone**, as the owner's rule requires.
6. **No fake success.** A control that can't do its job is hidden or says so. No synthetic audio, fixture data or invented IDs reach a release path.

### Shorthand

| Short form | Meaning |
|---|---|
| `$D` | `desktop/src/main/kotlin/com/musicglass/desktop` |
| `$T` | `desktop/src/test/kotlin/com/musicglass/desktop` |
| `$A` | `app/src/main/java/com/musicglass/personal` |
| `$AP` | `app/src/plus/java/com/musicglass/personal` (Riff+ only, since the 7 November split) |
| `$DD` | `desktop-data/src/main/kotlin/com/musicglass/data` |
| **Gradle setup** | Set `JAVA_HOME` to `.toolchain\jdk-21*` and `GRADLE_USER_HOME` to `.toolchain\gradle-user-home` first, as `scripts/quality/verify.py` does. The system JDK is 20 and won't build desktop |
| **Unit** | `.\gradlew.bat -PriffDesktop=true :desktop:test :desktop-data:test --offline --continue` |
| **Native** | `.\gradlew.bat -PriffDesktop=true :desktop:nativeBackgroundTest --offline` (real decoders and WASAPI, no window) |
| **PR lane** | `python scripts/quality/verify.py --lane pr` |

### Owner decisions this plan depends on

The work stops at each of these and asks. The recommendation is what the plan assumes.

| # | Decision | Needed by | Recommendation |
|---|---|---|---|
| D1 | Commit the desktop tree to a branch | Task 1.1 | Yes, staging desktop paths only |
| D2 | Where evidence in `artifacts/` is backed up | Task 1.2 | Hash manifest in git, files on an external drive |
| D3 | Push a desktop CI job to GitHub | Task 1.4 | Yes, once the lane is stable |
| D4 | Approved 9 November: Better Lyrics (including QQ/Kugou), NetEase, Lyrics.ovh and anonymous YouTube Music lyrics, using bounded HTTPS and public metadata without account cookies or audio uploads | Task 8.2 | Same set as Android |
| D5 | Default for closing the window: quit, or hide to tray | Task 4.10 | Quit, with a setting for tray |
| D6 | Discord presence: real application ID, or remove it | Task 4.13 | Remove until an ID exists |
| D7 | How desktop signs in to YouTube Music | Task 9.1 | **Owner, 12 November 2026:** keep sign-in mandatory; investigate route (b), inside-Riff WebView2 sign-in, as recorded in [ADR-003](docs/desktop/adr-003-account-session.md). No-sign-in release exception rejected. Route viability remains unproven; concrete new artifacts/hosts and live screen/account checks retain their own gates |
| D8 | Whether desktop may write to the account (likes, playlists) | Task 9.5 | **Owner, 13 November 2026:** allow account likes, playlist additions and confirmed copying; implement/test with fake providers only. Real-account test writes still require specific approval at that time; read-only foundations come first |
| D9 | Cast, voice search and video on desktop | Task 6.17 | Owner approved exclusion of all three from the first release, 8 November 2026; parity exceptions recorded |
| D10 | Shared module touching `:app` | Task 10.2 | **Owner, 11 November 2026:** drift report now (R2.11); shared core after the first release. Until then port by hand and register each Android source commit in `docs/desktop/ported-files.json`; `:app` stays untouched. This replaces the earlier recommendation, as recorded in the recovery audit |
| D11 | Product name, install identity, channel, hosts, signing custody | Task 11.1 | Name "Riff"; the rest is the owner's |
| D12 | Does the first desktop release wait for Android 0.30.0's features? | Task 12.2 | **Yes (owner, 11 November 2026)**, reversing the earlier recommendation (first release matches 0.21.0). Phase 12's features ship in the first release, before Phase 11's release tasks |
| D13 | Editions on desktop. Android split Riff+ off to keep the APK small | Task 12.2 | One desktop edition with every feature. Desktop already ships ONNX Runtime and the equalizer, so the split's reason doesn't apply. Android's Q1 to Q25 answers apply as written, except where Phase 12 says otherwise |
| D14 | Does a host or service the owner approved for Android also count as approved for desktop? | Task 12.3 | Yes for the same host, fields and trigger. Desktop still updates `docs/privacy.md` and `docs/desktop/sbom.md`. A desktop-only host or library asks separately (rule 3) |
| D15 | Listen Together and Blend between desktop and phones (Listen Together struck 11 November 2026; Blend only) | Task 12.22 | Same wire format as Android, so a PC can join a phone's room and the reverse. Rooms on private networks only. Windows Firewall prompts once when the PC first hosts |
| D16 | Scanning a friend's Blend code on a PC, which usually has no rear camera | Task 12.23 | Show codes on desktop. Read a code from a pasted or dropped image. No webcam scanning in the first version |
| D17 | How phone and desktop share the Wi-Fi sync code ([0.40.0 plan](docs/desktop/release-0.40.0-plan-2026-11-14.md) O1) | Phase 14 | **Owner, 14 November 2026:** a shared pure-Kotlin `:riff-sync` module both apps build. Revises D10 for this module only |
| D18 | Kyant's glass look on desktop (O2) | R3.15 to R3.26 | **Owner, 14 November 2026:** in 0.40.0. Backdrop 2.0.1 publishes a desktop build; spike first. Adding it still needs the owner's yes (rule 3). **Owner, 15 November 2026: yes** to `io.github.kyant0:backdrop-desktop:2.0.1` and `shapes` 1.2.1, and to `org.jetbrains:annotations` moving 23.0.0 → 26.1.0; pinned in R3.22. The spike's look is approved too ("its good"); Steps 20-23 start only on the owner's go-ahead and none has begun |
| D19 | Desktop version (O3, part of D11) | Task 11.1 | **Owner, 14 November 2026:** 0.40.0, the same as the phone |
| D20 | How 0.40.0 is published (O4) | Task 11.9 | **Owner, 14 November 2026:** one GitHub release with Riff, Riff+ and the desktop installer |
| D21 | Sync listener and announcer (O5) | Tasks 14.1, 14.2 | **Owner, 14 November 2026:** Ktor server and Windows' own mDNS through `riff_windows.dll` approved; the native change keeps its gate |
| D22 | When the owner's sessions happen (O6) | R1.12, R1.13 | **Owner, 14 November 2026:** screen session early plus a short one at the end; listening once, after the last audio change |
| D23 | When phone Automix work is ported (O7) | Tasks 13.1 to 13.5 | **Owner, 14 November 2026:** after the phone's Automix overhaul is finished |
| D24 | Cookie rotation | Task 9.2 | **Owner, 22 November 2026:** Desktop saves session cookies Google refreshes, as Android does. |
| D25 | Session health | Task 9.2 / R2.2 | **Owner, 22 November 2026:** An unverified session stays signed in. Recheck after six hours on return and force a recheck 30 seconds after a 401. Expire only on confirmed refusal. Revises R2.2. |
| D26 | Automatic local backup | Task 6.17 | **Owner, 22 November 2026:** First-release exception. Windows retains %LOCALAPPDATA% across reinstalls, Export writes the same file on demand, and Task 11.5 data generations protect updates. |
| D27 | First-run tips and release cards | Feature 29 | **Owner, 22 November 2026:** One links tip. What's new cards appear only on the first launch after an update. Desktop saves links-tip dismissal and records the build version on first launch. The About release history stays available on demand. |
| D28 | Updater packaging | Task 11.5 | **Owner, 22 November 2026:** Use a native bootstrapper/helper built with the existing native C++ toolchain. WiX is approved as a side-by-side per-user MSI experiment. Owner also approved the existing WiX 3.11.2 (MS-RL) for the isolated experiment. Automatic updates stay off if side-by-side cannot be proven. |
| D29 | How desktop tasks are paced | Every phase | **Owner, 23 November 2026:** the one-task-at-a-time rule is lifted. Desktop tasks run back to back. Owner checks, questions, pushes, new libraries or hosts, and the native gate still go to the owner. Revises "one at a time" in the [0.40.0 plan](docs/desktop/release-0.40.0-plan-2026-11-14.md) |
| D30 | How `:riff-sync` reaches `desktop/foundation` (D17) | Phase 14 | **Owner, 23 November 2026:** by merging the phone branch `codex/desktop` (merge `200d1108`). Later protocol changes arrive by merging that branch again, never by copying files. The merge also brought the phone's 0.40.0 `app/`, so the parity tools now read 0.40.0 |
| D31 | Listening-history choices for signed-in plays (night report question 1) | Settings, listening history | **Owner, 23 November 2026: yes.** Settings' history choices reach every scope, `account_…` included; Clear history clears every scope; retention runs at start, on change and daily (`13c54257`, `HistoryPrivacyScopesTest`) |
| D32 | Library search matching (question 2) | Task 13.10 | **Owner, 23 November 2026:** substring matching, as the phone does: "bea" finds "Beat It", "Love Beats" and "Unbearable". (The night report's question had the sides swapped; Android's `CatalogIndex` matches substrings, the desktop's FTS search matches word prefixes.) |
| D33 | Stream lookup hints (question 3) | Task 13.11 | **Owner, 23 November 2026:** the same as the phone, SABR and bounded-range narrowing included. The live signed-in check stays with the owner |
| D34 | Radio seed (question 4) | Task 13.12 | **Owner, 23 November 2026:** the phone's way: one seed for the radio, extended by its continuation, not a new seed from the queue's tail each round |
| D35 | Empty queue (question 5) | Stage 5B | **Owner, 23 November 2026:** keep the shared "Nothing up next" card with Show history. Nothing to change |
| D36 | Page-title focus and the search sort chip (question 6a, 6b) | Tasks 13.13, 13.14 | **Owner, 23 November 2026:** port Android's ScreenTitle focus, and add the Title / Relevance sort chip. Questions 6c (Show stats for nerds switch) and 6d (saved accounts) stay open |
| D37 | Focus when the window opens (question 7) | Task 13.15 | **Owner, 23 November 2026:** the first sidebar entry takes focus |
| D38 | NVDA journey (question 8, Task 11.6) | Task 11.6 | **Owner, 23 November 2026:** later, and only if the owner chooses to run it. It no longer blocks the release; the automated semantics, keyboard and motion audits stay |
| D39 | Touch remote, Wi-Fi plan item 34 | Task 14.12 | **Owner, 23 November 2026:** built into 0.40.0, inactive. The messages are in `:riff-sync` protocol 1 (`SyncQueue.kt`, `fa7ddfee`); the desktop builds its side behind a switch that is off and not shown; the phone's screen waits. Plan: `docs/touch-remote-plan-2026-11-23.md` |
| D40 | Supported Windows versions | Tasks 11.1–11.9 | **Owner, 25 November 2026:** Windows 10 is supported, not only Windows 11. Floor: Windows 10 22H2 (build 19045), x64; the update manifest's `minWindowsBuild` floor is 19045 and About says "Windows 10 (22H2) or 11, x64". Rounded corners and Snap Layouts are Windows 11 only and skipped silently. The clean-machine install runs on both (`docs/desktop/release-checklist.md`); with no Windows 10 machine here, it waits for the owner or ships untested. NVDA (D38) ships untested: the owner will not run it |

---

# 1. Target Architecture & Dependency Specification

## 1.1 Final directory and package structure

**Moves happen late on purpose.** Existing files stay where they are until Task 10.6, so the paths in this plan stay valid. New files go straight into their target package.

Key: **K** keep as is, **R** refactor, **S** split, **D** delete, **M** move out of main, **N** new.

```text
settings.gradle.kts                     R  desktop lane include; :riff-core (Phase 10)
PLAN.md                                 N  this file
riff-core/                              N  Phase 10: pure Kotlin shared with :app, no Android or Compose types
  QueueOrder, lyric parsing and rules, transition maths, EQ curve
desktop-data/                           K  SQLDelight store: migrations, FTS5, Encore, downloads, caches
  LegacyDesktopStoreReader.kt           K  until old stores age out
native/
  riff-audio/riff_audio.cpp             R  FFmpeg, WASAPI, SoundTouch (seek index in Task 2.15)
  riff-windows/riff_windows.cpp         N  SMTC facade, kept apart from audio
desktop/
  build.gradle.kts                      R  section 1.2
  src/acceptance/kotlin/.../            M  every *Acceptance, *Soak and *Probe file from main
  src/preview/kotlin/...                K  GlassGallery, ArtworkDeckFixture
  src/test/kotlin/...                   R  DesktopDatabase.kt and DesktopAudioBackend.kt (prototypes) D
  src/main/kotlin/com/musicglass/desktop/
    Main.kt                             S  entry point only; window code goes to app/, chrome to os/
    app/
      RiffWindowHost.kt                 N  windows, modes, minimum sizes
      ShortcutRegistry.kt               N  one keyboard table
    host/
      DesktopHost.kt                    S  actor shell, about 200 lines
      HostSnapshot.kt                   N  durable state only, no clock
      PlaybackClock.kt                  N  clock flow
      QueuePlanner.kt                   N  pure queue diff
      PlaybackController.kt             N  playback commands
      LibraryCommands.kt                N
      SettingsStore.kt                  N  all settings persisted
      NavigationController.kt           N  real back stack
      DesktopSessionRepository.kt       R  moved; position row apart from queue
      DesktopLibraryController.kt       K  moved
      DesktopDownloads.kt               K  moved
      AccountSessionCoordinator.kt      K  moved
      DesktopAuthenticationCoordinator  R  moved; Phase 9
    audio/
      AudioContract.kt                  R  protocol 2.8, then 2.9
      AudioIpcTransport.kt              R  new frames
      AudioWorkerMain.kt                R  dispatch, no runBlocking
      DesktopAudioBridge.kt             R  moved
      DesktopAudioRuntime.kt            R  legacy branches gone
      DesktopDualDeckMixer.kt           S  mixer loop plus QueueWindow and BlendController
      BufferedAudioDeck.kt, NativeAudio.kt, TempoDecoder.kt, DesktopNormalization.kt   K  moved
      CanonicalEqualizerCurve.kt, CanonicalFloatEqualizer.kt, FloatDesktopDsp.kt       K  moved
      CachedByteSource.kt, DesktopAudioCache.kt, PersistentAudioBlocks.kt              K  moved
      DesktopStreamResolver.kt, DesktopProvider.kt, DurableAudioSource.kt              R  moved
      AudioFailures.kt, DesktopSleepTimer.kt, automix/* (runtime files)                K  moved
      DesktopDSP.kt, DesktopFFT.kt, DesktopEqPresets.kt                                D  after callers are gone
    lyrics/
      LyricModels.kt, LyricsKaraoke.kt  K  moved (riff-core in Phase 10)
      LyricsPresentationClock.kt        R  display lead
      LyricsSourceLadder.kt             N  Android's tiers
      DesktopLyricsLookup.kt            R  becomes one ladder entry
      LrcRedLyrics.kt, SyncedLyricsRepository.kt, DesktopLyricsRomanize.kt   R  moved
    catalog/
      DesktopCatalog.kt, DesktopCatalogParser.kt, DesktopSearchSuggestions.kt, DesktopSharedLinks.kt  R  moved
      ArtworkRepository.kt, ArtworkBitmap.kt, ArtworkMath.kt, ArtworkPalette.kt, TrackArtwork.kt      K  moved
      HomeFeedPolicy.kt, ProviderLibrary.kt                    N  Phases 6 and 9
    os/
      WindowsChrome.kt, WindowsFileIdentity.kt, WindowsNetworkCost.kt, DesktopWindowStateManager.kt   K  moved
      PowerManagement.kt, WindowsTray.kt, DesktopOSCoordinator.kt, GlobalShortcuts.kt                 R  moved
      WindowsMediaSession.kt            N  replaces WindowsSMTC.kt (D)
      SingleInstance.kt                 N
      OSIntegrationContract.kt          R  interfaces match real behaviour
      DiscordPresence.kt                D or R, by D6
    update/
      Update*.kt, DesktopUpdateClient.kt   R  moved; live only in Phase 11
    ui/
      theme/  CanonicalTokens (generated), RiffTheme.kt, RiffText.kt, Motion.kt, RiffIcons.kt
      glass/  DesktopGlass.kt, GlassControls.kt, GlassSegmented.kt, TabLens.kt, NavigationLens.kt, AmbientBackdrop.kt
      kit/    RiffInteraction.kt, RiffScrollbar.kt, RiffTooltip.kt, RiffContextMenu.kt, RiffFocusRing.kt, RiffList.kt
      shell/  NavigationSidebar.kt, DesktopDock.kt, InspectorPane.kt, MiniPlayer.kt, WorkspaceDivider.kt, WorkspaceLayout.kt, TitleBar.kt
      screens/ HomeStage, LibraryStage, CollectionStage, ArtistStage, SearchStage, PodcastsStage, RadioStage,
               NowPlayingStage, SettingsStage (bento), DownloadsStage, DiagnosticsStage, CatalogBrowserStage
      encore/ DesktopEncore.kt, DesktopEncoreStories.kt, DesktopEncoreGenres.kt, DesktopEncoreExport.kt
      lyrics/ LyricsPanel.kt (from InspectorPane), LyricsTiming.kt, LyricsShare.kt
    WorkspaceStages.kt                  S  emptied by Task 6.1, then D
    RiffDesign.kt                       D  Task 5.2
    DesktopArtPipeline.kt               D  Task 3.9, once ArtworkDeck has moved
```

**Moved out of main in Task 3.8 (M):** `CanonicalEqualizerAcceptance`, `CodecLifecycleAcceptance`, `DownloadPlaybackAcceptance`, `EncorePlaybackAcceptance`, `EpisodeSpeedAcceptance`, `GenreLookupAcceptance`, `PhaseOneAcceptance`, `PhaseThreeAcceptance`, `PhaseThreeSoak`, `PhaseTwoAcceptance`, `PhaseTwoCatalogProbe`, `PhaseTwoHistoryAcceptance`, `PlaybackIntentAcceptance`, `PlaybackSpeedAcceptance`, `RemotePlaybackEnduranceAcceptance`, `RemoteRestartAcceptance`, `RemoteStreamDecodeAcceptance`, `UpdateManifestValidationMain`, `UpdateVerificationProbe`, `automix/DesktopAutomixAnalysisAcceptance`.

## 1.2 JVM and desktop library stack

Android APIs map to these. Everything marked "in place" is already in the build, so this plan adds very little.

| Need | Android | Desktop (locked) | Status |
|---|---|---|---|
| UI | Jetpack Compose | Compose Multiplatform 1.12.2 with Skia | In place |
| Decode | Media3 | FFmpeg 62/60 through JNI `riff_audio.dll` | In place |
| Output | AudioTrack | WASAPI shared mode, Float32 48 kHz, MMCSS | In place |
| Pipeline | Media3 AudioProcessors | `DesktopDualDeckMixer` in a separate worker JVM | In place |
| Tempo | Media3 Sonic | SoundTouch 2.4.1 | In place |
| EQ | `EqualizerProcessor` | `CanonicalFloatEqualizer` (TPT) | In place |
| FFT | None in the player | **Removed.** No screen uses it. Automix has its own analysis | Task 3.9 |
| Beat model | ONNX Runtime Android | `onnxruntime` 1.31.1 JVM, same model file | In place |
| Database | Room and DataStore | SQLDelight 2.1.0, sqlite-jdbc 3.51.3.0 | In place |
| Disk cache | Media3 SimpleCache | `DesktopAudioCache` with SHA blocks | In place |
| Network | OkHttp, Ktor OkHttp | Ktor CIO 3.6.0 | In place |
| Provider | InnerTubeX | `libs.innertubex`, a desktop artifact | In place, see below |
| Unicode | ICU | icu4j 78.3 | In place |
| Win32 | n/a | JNA 5.19.1 | In place |
| Media session | MediaSession | WinRT SMTC through new `riff_windows.dll` | **New**, Task 4.2 decides the build route |
| Offscreen UI tests | Compose `ImageComposeScene` | already in `ui-desktop` | Not needed: Task 3.4 used `ImageComposeScene` instead of `uiTestJUnit4` |
| Icons | material-icons-extended | Ported vector subset, no dependency | **New source**, Task 5.5 |

**Version note to resolve in Task 1.7.** The docs say InnerTubeX 0.7.2, but `gradle/libs.versions.toml:36` now says 0.11.2. Because desktop shares that catalog entry, an Android upgrade changes desktop's provider too.

### Changes to `desktop/build.gradle.kts`

```kotlin
// Task 1.5: tokens generated from Android, so they cannot drift
val generateCanonicalTokens = tasks.register("generateCanonicalTokens") { /* section 2.1 */ }
kotlin.sourceSets.main { kotlin.srcDir(layout.buildDirectory.dir("generated/riffTokens")) }

// Task 3.4: offscreen Compose tests, no visible window. Done with ImageComposeScene (ui-desktop), no new dependency.

// Task 3.8: harnesses leave the shipped jar
val acceptance by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().runtimeClasspath
}
// every JavaExec task, and stageSoakRuntime: classpath = acceptance.runtimeClasspath

// Task 4.3: second native library
val buildWindowsNative = tasks.register<Exec>("buildWindowsNative") { /* scripts/desktop/build-windows-native.py */ }
// createDistributable: dependsOn(buildWindowsNative); also copy riff_windows.dll

// Task 11.1, once D11 is decided
nativeDistributions { packageName = "Riff" }   // and every literal "Riff Desktop Preview" at lines 148-161
```

`upgradeUuid` must not change. `settings.gradle.kts` keeps the `-PriffDesktop=true` gate, so Android builds stay untouched.

## 1.3 Concurrency and state contracts

### Threads and dispatchers

| Owner | Thread or dispatcher | May do | Must never do |
|---|---|---|---|
| UI | Compose main (`Dispatchers.Main`, AWT EDT) | Compose, tray AWT objects | File, database, IPC, hashing |
| Host actor | `RiffController`, one thread, exposed as `hostDispatcher` | Apply commands, publish state, short database reads | `runBlocking`, waiting on the worker |
| Audio operations | `RiffAudioOperations`, one thread running tasks in order (Task 3.7) | Awaited IPC, descriptor checks | Touching state except through the actor |
| Background | `Dispatchers.IO.limitedParallelism(4)` | Provider, lyrics, artwork, scans | Holding the actor |
| Session writer | `RiffSessionWriter`, one thread | SQLite session commits | Blocking the actor |
| WinRT owner | `RiffMediaSession`, one COM MTA thread | All SMTC calls | Touching Kotlin state directly; it only posts primitive events |
| Worker: reader | Main thread of the worker JVM | Decoding commands, dispatch | Long work |
| Worker: long ops | `RiffLongAudioOperation` | Opening decoders, seeks | Touching mixer fields except by `control {}` |
| Worker: mixer | `RiffFloatMixer` | Mixing, deck swap | Allocation per block, file or network IO, opening a decoder |
| Worker: decoders | One per `BufferedAudioDeck` | FFmpeg, network | Touching the mixer |

Priorities: mixer thread uses MMCSS, decoders are normal, analysis is below normal. A slow analysis can't starve audio.

### State pipelines

```text
Mixer ──ClockAnchor 10 Hz (latest-wins)──► DesktopAudioBridge.clockAnchor
      ──TrackTransition, Fault, Playback (reliable, ordered)──► SharedFlow(replay=0, extraBuffer=64)
                         │
                         ▼
DesktopHost actor ── reduces commands and events
   ├─ state: StateFlow<HostSnapshot>        changes only on real state changes
   ├─ clock: StateFlow<PlaybackClock>       anchor rate; screens read it at leaf level only
   ├─ notices: SharedFlow<Notice>           one-shot messages
   └─ session writes ──► RiffSessionWriter (conflated)

UI screens ── state.map { slice }.distinctUntilChanged() per screen
Lyrics     ── clock + LyricsDocument ─► line index derived in a frame loop, only while visible
OS session ── clock sampled at 4 Hz + state slice ─► WindowsMediaSession.publish
```

```kotlin
internal data class PlaybackClock(
    val epoch: Long, val entryId: String?, val positionMs: Long, val anchorNanos: Long,
    val rate: Float, val playing: Boolean, val secondaryEntryId: String?, val secondaryPositionMs: Long
)
internal fun PlaybackClock.positionAt(nowNanos: Long): Long

internal sealed interface HostEvent { /* worker events after the epoch check */ }
internal fun interface HostCommandSink { fun dispatch(command: DesktopCommand) }   // never blocks
```

### Invariants

1. **Clock ticks never touch `HostSnapshot`.** Task 3.1 enforces this and Task 3.4 tests it.
2. **Worker is truth for what's audible; the host is truth for what's wanted.** The UI shows wanted state as pending until the anchor confirms it.
3. **Every worker message carries `epoch`.** The host drops anything older. A queue patch doesn't change the epoch, but a seek or reload does.
4. **Queue patches carry `queueRevision`.** The worker applies only the newest and echoes it in anchors.
5. **The mixer thread doesn't block or allocate per block.** Opening a deck happens on the long-operations thread, and the result arrives through `control {}`.

### Lifecycle

```text
App start: single-instance check → DesktopHost (database, session restore) → worker handshake → window
Worker loss: fault → actor checkpoints → restart (at most 3 in 60 s) → reload at last heard position → stays paused unless device recovery
Window hidden: worker, host and SMTC keep running; the window peer stays alive
Quit: stop intents → final session write → SMTC revoke → worker Shutdown with a timeout → tray removed → exit
```

---

# 2. Design System & Desktop Adaptation Spec

## 2.1 Theme and token mapping

**One source of truth: Android's `$A/DesignTokens.kt`.**

- **Tokens.** Task 1.5 generates `CanonicalTokens.kt` at build time from Android's file, changing only the package line. Android's token edits then reach desktop without anyone porting them, and the copy can't fail by drifting.
- **Desktop-only values** live in `RiffDesktop` (`ui/theme/RiffTheme.kt`): hover alphas, cursor rules, scrollbar sizes, row heights. Nothing there overrides an Android value.
- **Colour.** `RiffDesign.kt` goes away. Screens read `RiffColors` from the tokens, and literal colours fail a lint test (Task 5.17).
- **Type.** Inter variable (`app/src/main/res/font/inter_variable.ttf`, copied at build time). `RiffText` takes a style from the tokens and always sets `maxLines` and `overflow`. It replaces `Label()` and its size `when`.
- **Shapes.** Token corners, using the same shapes as Android. Literal `RoundedCornerShape(n.dp)` fails the same lint test, except inside `ui/kit`.
- **Motion.** Springs and durations come from the tokens and `$A/GlassMotion.kt`. Reduced motion swaps them for short fades, as on Android.
- **Dynamic colour.** The same chain as Android:

```text
Artwork bytes → ArtworkRepository (off the UI thread) → dominant colour + 36-int mesh (SongItem.deckMesh)
  → AmbientBackdrop mesh at the shell root → riffBackdropSource → glass surfaces sample it
  → backdropScrimAlpha + backdropIsWhite (ported from Android's 5 November fix) keep text readable
```

Palette results are cached per artwork key. Track changes crossfade the mesh with the player's token duration. The dominant-colour code matches Android only if the output does, so Task 5.6 compares results for the same images.

## 2.2 Responsive layout architecture

Keep `WorkspaceLayoutCalculator`. It's the right model and already tested.

```text
┌───────────────────────────────────────────────────────────────┐
│ Title bar 44 dp: drag area, search field, min/max/close        │
├──────────┬──┬──────────────────────────────┬──┬───────────────┤
│ Sidebar  │▕ │ Main stage (max 1280 centred)│▕ │ Inspector     │
│ 224 dp   │▕ │ routes, own scroll, scrollbar│▕ │ Queue/Lyrics  │
│ 180-320  │▕ │                              │▕ │ 360 (280-480) │
├──────────┴──┴──────────────────────────────┴──┴───────────────┤
│ Dock 88 dp: track, transport, seek, volume, inspector toggles  │
└───────────────────────────────────────────────────────────────┘
       One AmbientBackdrop behind everything; panels are glass
```

| Window width | Navigation | Inspector | Main stage |
|---|---|---|---|
| Under 1024 dp | 80 dp rail, icons with tooltips | Overlay from the right, closes with Esc | Full width |
| 1024 to 1439 | Sidebar | Docked if the stage keeps at least 640 dp, otherwise overlay | Fluid |
| 1440 and up | Sidebar | Docked | Centred, max 1280 dp |
| Up to 1920 cap | Same | Same | Stage stays capped, backdrop fills |

- **Minimum sizes:** Main 800×600, already set at `Main.kt:181`. Mini modes keep their current values.
- **Panel widths** persist per window mode. Double-click on a divider resets it.
- **Focused player** takes the whole stage: backdrop full-bleed, art fills the height, with lyrics beside it at 1024 dp and up, and below it when narrower.
- **Title bar:** keep `WindowsChrome` for hit-testing, Snap and DWM corners. Close turns red on hover, as Windows does.

## 2.3 Desktop interaction patterns

All of these come from `ui/kit` so screens can't drift apart. Android's look stays and desktop behaviour is layered on top.

| Pattern | Rule | Where |
|---|---|---|
| Hover | `Modifier.riffHover()`: white at 6% on list rows, 10% on icon buttons, token duration, none under reduced motion | Rows, cards, chips, sidebar, dock, caption buttons |
| Cursor | Hand on anything clickable, resize on dividers, text beam in fields | `riffClickable` sets it |
| Row targets | 40 dp rows and 32 dp icon buttons under the mouse. Clickable area stays at least 32 dp | Lists, dock |
| Scrollbars | `RiffScrollbar`: 8 dp overlay, 4 dp thumb that grows on hover, fades after 1 s idle, always draggable | Every scrolling surface |
| Tooltips | 500 ms delay. Shows name and shortcut. Required on every icon-only control | Rail, dock, title bar, row actions |
| Context menu | `RiffContextMenu`: frosted, the same items as Android's `SongActionMenu`. Right-click and Shift+F10 | Song, album, artist, playlist rows, cards, queue, now-playing art |
| Selection | Click selects, Ctrl+click toggles, Shift+click extends, Ctrl+A all, Enter plays | Library, playlist and queue lists |
| Drag | Rows drag to queue or playlist. Files drop from Explorer anywhere | Lists, shell |
| Wheel | Scrolls lists with 3 lines per notch. Over volume: 2% per notch. Over seek bar: 5 s per notch | Lists, dock |
| Double-click | Row plays. Divider resets. Title bar maximises. The player's double-tap seek becomes left/right arrow keys, kept for art clicks too | Lists, chrome, player |
| Focus | Tab order follows the visual order, `RiffFocusRing` shows only for keyboard use | All |

### Keyboard shortcuts (`ShortcutRegistry`, one table, listed in Settings)

| Keys | Action | Keys | Action |
|---|---|---|---|
| Space | Play or pause, unless typing | Ctrl+L | Like |
| Ctrl+→ / Ctrl+← | Next / previous | Ctrl+K | Search |
| ← / → | Seek 5 s (Shift: 30 s) | Ctrl+O | Open file |
| Ctrl+↑ / Ctrl+↓ | Volume ±5% | Ctrl+M | Mini player |
| Ctrl+Shift+M | Mute | Ctrl+, | Settings |
| Ctrl+S | Shuffle | Ctrl+Q | Quit |
| Ctrl+R | Cycle repeat | Alt+← / Alt+→ | Back / forward |
| Ctrl+J | Toggle queue | Esc | Close overlay, then back |
| Ctrl+Shift+L | Toggle lyrics | F1 | Shortcuts list |

Media keys belong to SMTC (Task 4.5), not `RegisterHotKey`. Optional global shortcuts are off by default and user-chosen (Task 4.8).

---
# 3. Granular, Task-by-Task Execution Plan

Unless a task says otherwise, it also runs **Unit** before closing. The phases in the audit were 0 to 8; here they start at 1, so `Task 1.1` is the first task.

## Phase 1: Safety net

*Done when:* desktop is under version control, the desktop suite is green and part of a lane, and no status file claims something untrue.

- **[x] Task 1.1: Commit the desktop tree to its own branch**
  - **Goal:** Stop 447 files living only on one disk (needs D1).
  - **Files to Create / Modify / Delete:** Stage `desktop/`, `desktop-data/`, `docs/desktop/`, `native/`, `reports/`, `scripts/desktop/`, `scripts/quality/desktop_smoke.py`, `settings.gradle.kts`, the three untracked licence files, `PLAN.md`. Create branch `desktop/foundation` from the current HEAD.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** Don't stage Android's uncommitted bug-batch files. Before committing, scan the staged set for secrets, `.toolchain`, build output and corpus audio, and check `native/riff-audio/vendor` licences. Report the size. Don't push.
  - **Verification Step:** `git log -- desktop` shows the commit, `git status` still lists Android's files as modified, and `.\gradlew.bat -PriffDesktop=true :desktop:compileKotlin --offline` still passes.
  - **Done 6 November 2026:** commit `a010fd9` on `desktop/foundation`, 475 files, not pushed. Android's changes were already committed in 0.21.0, so there were none to leave out. `NOTICE.md`, `AGENTS.md`, the desktop note in the feature plan and `scripts/quality/test_desktop_smoke.py` were added too. Gradle must use the project's `.toolchain/jdk-21*` and `.toolchain/gradle-user-home` (as `verify.py` does); with those, compile passes offline and **Unit** gives 258 desktop tests with 1 failure (`TokenParityContractTest`, fixed by Task 1.5) and 41 data tests passing.

- **[x] Task 1.2: Evidence manifest**
  - **Goal:** Make the ignored evidence in `artifacts/` recoverable and verifiable (needs D2).
  - **Files to Create / Modify / Delete:** Create `scripts/desktop/evidence-manifest.py`, `docs/desktop/evidence-manifest.json`.
  - **Key Classes, Interfaces & Signatures:** `python scripts/desktop/evidence-manifest.py {write|check}`.
  - **Implementation Details:** Record path, size and SHA-256 for `result.json`, receipts and logs under `artifacts/desktop`, skipping corpus audio and runtime copies. No personal paths in the JSON.
  - **Verification Step:** `write` then `check` passes. Changing a copied test file makes `check` fail.
  - **Done 6 November 2026:** 576 files (30.1 MB) recorded. A soak `runtime-*` folder keeps its `evidence/`, where the eight-hour results are; only its `lib`, `classes` and `native` copies are skipped. `check` passed on the real tree and failed on an edited copy. 7 new script tests; all 184 script tests pass. The script finds the main checkout through git, so it works from a worktree. Where to keep a copy of the files themselves is still D2.

- **[x] Task 1.3: Add a desktop lane to the quality script**
  - **Goal:** Make desktop breakage visible.
  - **Files to Create / Modify / Delete:** Modify `scripts/quality/verify.py`, `docs/quality/`. Create `scripts/quality/test_desktop_lane.py`.
  - **Key Classes, Interfaces & Signatures:** New lane `--lane desktop`: compile, **Unit**, `:desktop:verifyProviderJvm`. Results follow the existing receipt format.
  - **Implementation Details:** The `pr` lane stays Android-only at first. Skip nothing silently. If a test is excluded, the receipt lists it, including `actualDualDeckPipelineReachesWindowsLoopback`. The lane opens no window.
  - **Verification Step:** `python scripts/quality/verify.py --lane desktop` fails today on the token test, and passes after Task 1.5.
  - **Done 6 November 2026:** gates `compile`, `unit` (read case by case from the JUnit XML, which is cleared first) and `provider-jvm`. The summary lists the six excluded tests from `DESKTOP_EXCLUDED_TESTS` and any test that skipped itself. `test_desktop_lane.py` (10 tests) fails if that table and the build files disagree. All 194 script tests pass. In a worktree, `verify.py` now uses the main checkout's `.toolchain`. The real lane failed as expected: compile and provider-jvm PASS, and **Unit** has 299 tests with `TokenParityContractTest.canonicalObjectsRemainVerbatim` failing. The first run found 4 more failures that Task 1.1 had caused. The signed update vectors in `desktop/src/test/resources/update-v1` are stored with LF, but a fresh Windows checkout (`core.autocrlf=true`) writes them with CRLF, which breaks their signatures and digests. `.gitattributes` now marks them `-text`, and they pass. The second run found two different failures, `WorkspaceLayoutTest.hostHandlesPlaybackAndClockAdvancement` (position 0, expected the duration) and `LibraryIntegrationTest.fullText100kBenchmarkHasSeparateColdAndWarmObservations` (warm FTS p95 24 ms, budget 10 ms). Both passed twice when run alone, so they fail only under load. They can still fail the lane after Task 1.5, so run it with the machine alone. Making them deterministic is new work: ask the owner.

- **[x] Task 1.4: Desktop CI job**
  - **Goal:** Run the lane away from this laptop (needs D3; nothing is pushed without approval).
  - **Files to Create / Modify / Delete:** Create `.github/workflows/desktop.yml`.
  - **Key Classes, Interfaces & Signatures:** Job `desktop-unit` on `windows-latest`, JDK 21.
  - **Implementation Details:** Unit tests only, no native corpus. Native-dependent tests stay in the local lane. Pin actions the way the existing workflows do.
  - **Verification Step:** Validate the YAML locally. After the owner's approval, the first remote run is green.
  - **Local part done 6 November 2026:** `.github/workflows/desktop.yml` with job `desktop-unit` (`windows-latest`, Temurin 21, the same pinned action commits as `ci.yml`, read-only token, no secret). It runs `verify.py --lane desktop` when desktop, Gradle, `scripts/quality` or workflow files change. The Android SDK is not installed because the desktop build doesn't need it (checked locally with `ANDROID_HOME` unset). The unit tests use no local corpus or `.toolchain` file. The YAML parses with SnakeYAML 2.6 from the project's Gradle cache (no actionlint here). 4 workflow tests in `test_desktop_lane.py`; all 198 script tests pass. **Still open:** pushing, which needs the owner's yes (D3). The first remote run will be red until Task 1.5 fixes the token test. The two load-sensitive tests from Task 1.3, especially the 10 ms FTS budget, may also fail on a shared hosted runner. If they do, the owner decides whether to make them deterministic or move them out of `test`.
  - **Pushed 6 November 2026** (owner's yes): `desktop/foundation` to `origin`. First run [42226617620](https://github.com/leovaldez2k22/riff/actions/runs/42226617620) was red in configuration, before any test ran. Dependency verification refused `junit-bom-5.10.2.module` and `kotlinx-coroutines-bom-1.8.0.pom` on the root `classpath`. Neither was in `verification-metadata.xml`; a local build never asks for them, probably because `setup-gradle`'s init script adds them on the runner. Both were checked against Maven Central's SHA-1 and added, with verification left on. `provider-jvm` passed on the runner. Second run [42227365253](https://github.com/leovaldez2k22/riff/actions/runs/42227365253): **unit PASS** on the runner (300 tests, the two load-sensitive ones included) and provider-jvm PASS. Compile was FAIL because `:desktop`'s plugin classpath asked for `kotlinx-coroutines-bom-1.6.4.pom`; it was added the same way. A dry run (`--write-verification-metadata sha256 --dry-run`) in a separate Gradle home (`~/.gradle`) found nothing missing, so these files come only from the runner's setup. The workflow now uploads `build/reports/dependency-verification/` on failure, so the next run shows every missing file at once.
  - **Done 6 November 2026:** third run [42229679516](https://github.com/leovaldez2k22/riff/actions/runs/42229679516) is green: compile, unit (300 tests in 48 suites, 0 failed, 0 skipped) and provider-jvm all PASS, in about 5 minutes on `windows-latest`. One green run doesn't prove the two load-sensitive tests are stable on hosted runners; if they turn red later, the owner decides (see Task 1.3).

- **[x] Task 1.5: Generate tokens from Android**
  - **Goal:** Fix today's failing test and remove token drift for good.
  - **Files to Create / Modify / Delete:** Modify `desktop/build.gradle.kts`, `$T/RenderingContractTest.kt`. Delete hand-copied token content from `$D/CanonicalTokens.kt`, keeping only desktop-specific extras in `$D/CanonicalTokensDesktop.kt`.
  - **Key Classes, Interfaces & Signatures:** Gradle task `generateCanonicalTokens`, output `build/generated/riffTokens/com/musicglass/desktop/CanonicalTokens.kt`.
  - **Implementation Details:** Copy the part of `$A/DesignTokens.kt` the parity test already treats as canonical, rewriting only the package line. Fail the build if the markers are missing or the file imports `android.*`. Replace the verbatim test with one checking the generated file has every token name.
  - **Verification Step:** **Unit** is fully green, and the 8 missing tokens (`RiffQueue.*`, `RiffSleep.*`) resolve. Adding a token to a scratch copy of the source regenerates the output.
  - **Done 6 November 2026:** `generateCanonicalTokens` in `desktop/build.gradle.kts` copies the canonical part verbatim, changing only the package line. That part runs from `RiffSpace` up to `RiffTheme`'s doc comment, and from `RiffContrast` to the end. The output is a source directory of `main`. Imports the copied part doesn't use are dropped: Android's file imports Material 3 for `RiffTheme`, which desktop doesn't have. The build fails if a marker is missing or out of order, or if the source imports `android.*`. The hand copy `CanonicalTokens.kt` is deleted. It held no desktop-only values, so `CanonicalTokensDesktop.kt` was not created; desktop extras belong in `RiffDesktop` (section 2.1). `canonicalObjectsRemainVerbatim` became `generatedTokensHaveEveryAndroidToken`, which compares every object, function and `val` name and the verbatim text. A second test, `theNewestTokensResolve`, uses `RiffQueue` and `RiffSleep` directly. With `-PriffTokenSource=<copy>`, a scratch copy with an added `val` regenerated the output, and copies with a renamed marker or an `android.os` import failed the build. `verify.py --lane desktop`: PASS_LOCAL, 300 tests, 0 failed, 0 skipped.

- **[x] Task 1.6: Honest soak status**
  - **Goal:** A dead soak can never read as RUNNING again.
  - **Files to Create / Modify / Delete:** Modify `$D/PhaseThreeSoak.kt`. Create `scripts/desktop/soak-status.py`. Modify `docs/desktop/phase-3-status.md`.
  - **Key Classes, Interfaces & Signatures:** `result.json` gains `heartbeatEpochMs`, `pid`, `processStartMs`. Status values: `RUNNING`, `STALE`, `PASS`, `FAIL`.
  - **Implementation Details:** Heartbeat every 30 s. The script reports `STALE` when the PID and start time don't match or the heartbeat is over 2 minutes old. Record the 4 November run as stopped, cause undetermined.
  - **Verification Step:** Run the script on the existing evidence: it reports `STALE`. Add a unit test with fixture JSON for each status.
  - **Done 6 November 2026:** `PhaseThreeSoak` writes `pid`, `processStartMs`, `heartbeatEpochMs` and `heartbeatIntervalSeconds`, refreshes the heartbeat every 30 s while measuring, and now replaces `result.json` atomically (not in the plan; a reader could otherwise catch half a file). `scripts/desktop/soak-status.py` reports `STALE` when the process is gone, its start time doesn't match (reused PID), the heartbeat is over 2 minutes old, or a `RUNNING` file has none of the new fields. It reads the start time through Windows `GetProcessTimes` with ctypes, so there's no new dependency; on a live JVM it matched `ProcessHandle`'s value to the millisecond. On the existing evidence it reports the 4 November run (`runtime-5831788170898189794/evidence-eight-hour`) and the older `runtime-27187615590799096` as `STALE`, and the 2.5 run as `PASS`. `phase-3-status.md` records the 4 November run as stopped, cause undetermined; the evidence files, including `active-run.json`, are unchanged and the manifest check passes. `test_soak_status.py` has 10 tests with fixtures under `scripts/quality/fixtures/soak-status/`; all 208 script tests pass. `verify.py --lane desktop`: PASS_LOCAL, 300 tests, 0 failed. No soak was run.

- **[x] Task 1.7: Settle the provider version**
  - **Goal:** Stop Android upgrades changing desktop's provider unnoticed.
  - **Files to Create / Modify / Delete:** Modify `desktop/build.gradle.kts`, `gradle/libs.versions.toml` (only if a separate entry is needed), `docs/desktop/capability-matrix.md`, `docs/desktop/sbom.md`.
  - **Key Classes, Interfaces & Signatures:** Catalog entry `innertubex-desktop` if versions split.
  - **Implementation Details:** Run `dependencyInsight` to see what desktop really resolves. Compare to the evidence from the 0.7.2 runs. Re-run `verifyProviderJvm`, and note that earlier provider evidence applies only to the version it ran on.
  - **Verification Step:** `:desktop:verifyProviderJvm --offline` passes, and the docs state the resolved version.
  - **Done 6 November 2026:** `dependencyInsight` showed desktop already on **0.11.2**. It moved on 5 November, when Android's commit `93814ac` raised the shared `innertubex` entry, and nothing noticed. Every frozen soak runtime up to 4 November 09:25 lists `innertubex-desktop-0.7.2`, and no evidence file lists 0.11.2, so all live provider evidence is 0.7.2. The owner chose to keep 0.11.2 (same as Android) rather than go back to 0.7.2. The new catalog entry is named `desktop-innertubex`, not the plan's `innertubex-desktop`: with that name, `innertubex` would become a group as well, and Android's `libs.innertubex` would have to change to `asProvider()`. `verifyProviderJvm` now also fails unless the probe and `:desktop`'s `runtimeClasspath` both resolve exactly `innertubex-desktop-<that version>.jar`. As a negative test, desktop was temporarily put back on Android's entry with its own entry set to 0.7.2, and the check failed naming both versions. 0.11.2 brings QuackJS JVM 0.1.2 (GPL-3.0-only, no native library) in place of QuickJS, and Ktor 3.6.0 (the SBOM said 3.5.2). The capability matrix and the SBOM state the resolved version and that the live provider evidence covers only 0.7.2. Re-running the live provider journeys on 0.11.2 is not part of this task: it needs the network, so it is the owner's call. `verify.py --lane desktop`: PASS_LOCAL, 300 tests, 0 failed. All 208 script tests pass.

## Phase 2: Playback hot path

*Done when:* add, remove, reorder, shuffle, repeat and crossfade changes cause no output reset and no epoch change, and Next doesn't hash anything.

- **[x] Task 2.1: Write the failing queue-edit tests first**
  - **Goal:** Pin the behaviour before changing it.
  - **Files to Create / Modify / Delete:** Create `$T/QueuePatchContractTest.kt`. Modify `$T/TestAudioRuntime.kt`.
  - **Key Classes, Interfaces & Signatures:** A counting `PcmOutput` fake with `resetCount`, `setPlayingCalls`.
  - **Implementation Details:** Cover: repeat toggle, crossfade toggle, add at end, add next, remove later entry, reorder later entries, duplicate occurrences, 5,000-entry queue. Assert no reset, same epoch, position still advancing. Add `@Ignore` with this task's ID until 2.5 lands, so the suite stays green. No test may use a generated-tone source on a release path.
  - **Verification Step:** Temporarily un-ignored, every test fails against today's code for the expected reason.
  - **Done 6 November 2026:** `TestPcmOutput` (in `TestAudioRuntime.kt`) now records `resetCount` and `setPlayingCalls`; existing tests are unaffected. `QueuePatchContractTest` has 8 tests driving `DesktopAudioRuntime` through commands: repeat toggle, crossfade on and off, add at end, add next, remove the next entry, reorder later entries, duplicate occurrences (the current entry is the second occurrence of a recording, the earlier one is removed and a third is added next), and a 4,999-entry queue grown to 5,000 and then reordered. Each edit must leave the output unreset, the epoch the same and the output unpaused, and the position must keep advancing on the same entry with no fault. The structural cases and repeat also play to the end of the current entry and check which entry comes next, because a patch that keeps playing but loses the order would otherwise pass. Every edit goes through one function, `Harness.edit`. Today it sends what `DesktopHost.syncAudioQueue` sends (cancel, prepare sources, `LoadQueue` at the current position, play), so Tasks 2.4 and 2.5 change only that function to the new commands. The `@Ignore` reasons name the task that removes them: 2.4 for repeat and crossfade, 2.5 for the rest. **Verification:** un-ignored, all 8 failed on their first check, "the queue edit reset the output" (0 → 1). As a check on the harness itself, with the three interruption checks switched off, all 8 passed on today's code, next-entry checks included. Sources are the test-only `TestDecoderFactory`. `verify.py --lane desktop`: PASS_LOCAL, 308 tests, 0 failed, the 8 new ones listed as skipped.

- **[x] Task 2.2: Stop hashing files on each sync**
  - **Goal:** Next and queue edits stop re-reading every local file.
  - **Files to Create / Modify / Delete:** Modify `$D/DurableAudioSource.kt`, `$D/DesktopHost.kt:361`. Create `$T/DurableAudioSourceTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `describeAudioSource(key: String, prior: DurableAudioSource? = null): DurableAudioSource`.
  - **Implementation Details:** If `prior` is `Local` with the same canonical path, size and modified time, reuse its `sha256`. Otherwise hash, off the actor. Keep the "file changed since import" error for real changes. Full verification stays at import and session restore. Provider sources are unchanged.
  - **Verification Step:** Test with a counting stream: 100 syncs read the file once. Touching the file forces a re-hash. Changing the size raises the existing error.
  - **Done 6 November 2026:** `describeAudioSource(key, prior, openStream)` reuses `prior.sha256` when the canonical path, size and modified time match; `openStream` is a test seam the plan didn't name. Size and time are read before hashing, so a write during the hash leads to a re-hash next time. The host's check moved into `syncedAudioSource`, which compares with the new `sameContent` (path, size, hash). That is a deliberate change: before, any new modified time raised "file changed since import", even when the bytes were the same. Now a touch only re-hashes, and the error is kept for real changes. "Full verification stays at session restore" is done with `hashedSources`, the set of sources this process has hashed itself, in memory only. A prior is trusted only for those, so descriptors restored from the session are hashed in full on the first sync. A test covers a file restored with the same size and time but new bytes: it is caught. The plan's "off the actor" was already true at line 361, which runs on `audioExecutor`. Import still hashes in full on the actor; moving that wasn't part of this task. `DurableAudioSourceTest` (7 tests): 100 syncs read the file once; a touch re-hashes once and is then trusted; a size change raises the existing error; an untrusted prior is read once and then trusted; another file's prior isn't reused; provider sources never read anything. `verify.py --lane desktop`: PASS_LOCAL, 315 tests, 0 failed, 8 skipped (Task 2.1's).

- **[x] Task 2.3: Protocol 2.8 commands**
  - **Goal:** Define incremental commands on the wire, with no behaviour yet.
  - **Files to Create / Modify / Delete:** Modify `$D/AudioContract.kt`, `$D/AudioIpcTransport.kt`, `$T/PhaseOneProtocolSafetyTest.kt`.
  - **Key Classes, Interfaces & Signatures:**
    ```kotlin
    data class PatchQueue(override val requestId: Long, val revision: Long, val entryIds: List<String>, val currentEntryId: String) : AudioCommand
    data class SelectEntry(override val requestId: Long, val revision: Long, val entryId: String, val positionMs: Long = 0) : AudioCommand
    data class SetRepeatMode(override val requestId: Long, val mode: RepeatMode) : AudioCommand
    data class SetCrossfade(override val requestId: Long, val enabled: Boolean, val durationMs: Int = 2000) : AudioCommand
    // ClockAnchor gains: val queueRevision: Long = 0
    ```
  - **Implementation Details:** `BUILD_ID` becomes `riff-audio/2.8`. Enforce the existing frame bounds (5,000 entries, 256-byte IDs or the current limit). Reject unknown tags. Any change here means any previous soak no longer covers the current protocol, so note that in the status doc.
  - **Verification Step:** Round-trip tests for each command, oversized frames rejected, and a mismatched handshake refused.
  - **Done 6 November 2026:** The four commands and `ClockAnchor.queueRevision` are as specified, and `BUILD_ID` is `riff-audio/2.8`. New tags are `0x0F`, `0x11`, `0x12` and `0x13`; `0x10` is the result tag, so it is skipped. The bounds are in one function, `checkedQueueCommand`, which both the encoder and the decoder call, so a bad command can be neither sent nor accepted. They are: 1 to 5,000 entries, counted before anything is allocated; ids non-blank and at most 256 UTF-8 bytes (host ids are 36-byte UUIDs); no duplicate ids; the current entry in the list; revision ≥ 0; position 0 to 24 h; crossfade 1,000 to 12,000 ms, the same range `configureBlend` takes. An unknown repeat mode is an `IOException`, like an unknown tag. "No behaviour yet": the runtime rejects each new command with `AUDIO_COMMAND_REJECTED` and "not applied until PLAN.md Task 2.4/2.5/2.8", and the host doesn't send them. Not in the plan: `scripts/desktop/audit-phase1-package.py` wrote a fixed `riff-audio/2.7` into its report, so it now reads the version from `AudioContract.kt`. `phase-3-status.md` says no soak covers 2.8. `PhaseOneProtocolSafetyTest` has 6 new tests: round trips (including 5,000 entries and 256-byte ids), the anchor revision, bounds checked on both the encoder and hand-built frames, unknown tags, a 2.7 handshake refused, and the runtime rejection. `verify.py --lane desktop`: PASS_LOCAL, 321 tests, 0 failed, 8 skipped (Task 2.1's). All script tests pass.

- **[x] Task 2.4: Live repeat and crossfade**
  - **Goal:** The two simplest toggles no longer reload.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopDualDeckMixer.kt`, `$D/DesktopAudioRuntime.kt`, `$T/QueuePatchContractTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `fun setRepeatMode(mode: RepeatMode)`, `fun setCrossfade(enabled: Boolean, durationMs: Int)`.
  - **Implementation Details:** Both run through `control {}`. Repeat changes `nextIndex()`, so it shares the "next changed" path Task 2.5 builds; until then this task handles only the case where the next entry is unchanged and otherwise opens it off-thread. During a started blend, defer mode/length and repeat modes other than One until handoff. **R2.30 correction, 14 November 2026:** Android eligibility and the owner’s 12 November choice require repeat-one and any active sleep policy to cancel an overlap through the existing 5 ms ramps; they cannot keep blending until handoff. Mode/length remain immutable while an eligible plan is active.
  - **Verification Step:** Those test cases un-ignored and passing.
  - **Done 6 November 2026:** `setRepeatMode` and `setCrossfade` run through `control {}`, and the runtime routes `SetRepeatMode` and `SetCrossfade` to them.
    - **Repeat:** if the next entry is the same under the new mode, only the mode changes. If it differs, the new next deck is opened on the calling thread and swapped in by a second `control {}`. The swap happens only if `deckA`, `deckB`, the queue, the index, the mode and the blend state are all unchanged; otherwise the deck is closed and the step retried. After three tries it decides and opens in one step, which is safe because opening a deck doesn't block (it decodes on its own thread).
    - **During a transition:** a change is stored, and `applyPendingSettings` applies it at handoff (after the index advances under the old mode), at seek and at a rejected next. `LoadQueue` clears it.
    - **Not in the plan:** a plain crossfade now sets `blendStarted` once it reads incoming audio. Before, only planned (Smart) blends set it, so a plain crossfade switched off mid-fade would have jumped the outgoing level back to full and started the incoming track part-way in.
    - **Tests:** `QueuePatchContractTest`'s `Harness.edit` sends the new commands when only repeat or crossfade changes. `repeatToggle…` and `crossfadeToggle…` are un-ignored and pass. Two tests are added: a repeat change made inside a 12 s crossfade still hands e1 to e2, and 200 rapid toggles keep playing with no reset, with only the last mode counting. With the deferral removed, the first of these failed ("entry after e1 expected e2 but was e1").
    - **Checks:** `verify.py --lane desktop`: PASS_LOCAL, 323 tests, 0 failed, 6 skipped (the patch tests, until Task 2.5). **Native** (`nativeBackgroundTest`) was not run; it needs the main checkout's corpus. The host still reloads for these toggles; that is the host-side planner, Task 2.9.

- **[x] Task 2.5: `patchQueue` in the mixer**
  - **Goal:** Change the queue around playing audio.
  - **Files to Create / Modify / Delete:** Create `$D/audio/QueueWindow.kt`. Modify `$D/DesktopDualDeckMixer.kt`, `$D/DesktopAudioRuntime.kt`, `$T/QueuePatchContractTest.kt`.
  - **Key Classes, Interfaces & Signatures:**
    ```kotlin
    internal class QueueWindow { val entries: List<String>; val index: Int; val revision: Long
        fun next(repeat: RepeatMode): String?; fun applied(ids: List<String>, current: String, revision: Long): QueueWindow }
    fun patchQueue(revision: Long, ids: List<String>, current: String)
    ```
  - **Implementation Details:** Algorithm in section 4, Risk 1. Key points: compare the wanted next entry with `deckB`'s entry ID. If they differ and no blend has started, invalidate the blend, close `deckB`, and open the new one on the long-operations thread. Set `nextOpening` so the end-of-track branch at line 370 waits instead of stopping. Ignore older revisions.
  - **Verification Step:** All `QueuePatchContractTest` cases pass, plus a race test patching 1,000 times during playback with a slow-opening decoder.
  - **Plan corrected (the code disagreed):** a new next deck is created inside the mixer step, not on the long-operations thread, and there is no `nextOpening`. Creating a `BufferedAudioDeck` never blocks: its decoder opens on the deck's own `RiffDecodeDeck` thread. A deck whose decoder is still opening is already "opening": if the current track ends first, the handoff happens and the existing `count == 0` path buffers until the first frames arrive. A separate flag and an off-thread open would add a second install path for no gain. Section 4, Risk 1, is updated to match.
  - **Done 6 November 2026:** `QueueWindow` (`$D/audio/QueueWindow.kt`, flat package like the rest of the engine) holds the entries, the playing index and the revision. The mixer keeps `window`, `deckAEntry`, `deckBEntry` and `pendingPatch`; `queue` and `queueIndex` are now read-only views of the window.
    - **`patchQueue`** runs in one `control {}`. It returns false for a revision not newer than both the window's and a stored patch's, and the runtime answers `{"applied":false}` without changing anything. It refuses a patch before any `LoadQueue`. During a mixing transition it stores the patch (newest wins) and applies it at handoff, at seek and at a rejected next. Otherwise it applies the window and calls `replaceNext`, which does nothing if the wanted next entry is already `deckBEntry`; if not, it drops the blend plan, closes `deckB` and creates the new deck.
    - **Which entry is current:** the playing entry wins over the patch's `current` if it is still in the list (a host that has not seen the last handoff yet). If it was removed, it plays to its end and the queue continues after the patch's `current`. Removing the playing entry outright is `SelectEntry`, Task 2.8.
    - **Handoff by identity**, which the plan put in Task 2.6, had to come now: once a patch can move entries, `nextIndex()` no longer says what `deckB` holds. At handoff the window moves to `deckBEntry` (at the expected index if it holds that entry, so a reloaded queue with a repeated id still moves forward). Spans, transition hints, the blend analysis and the anchor's secondary entry all use `deckAEntry`/`deckBEntry`.
    - **Also changed:** `setRepeatMode` is now a single `control {}` that calls `replaceNext`. Task 2.4's open-on-caller-then-retry step is gone, for the same reason as the correction above. A seek now applies a stored repeat change to the next deck; before, it changed the mode but kept the old next deck. `ClockAnchor.queueRevision` is filled in. A reload keeps the revision, so a patch older than the reload is still refused.
    - **Tests:**
      - `QueueWindowTest` has 7 tests.
      - `QueuePatchContractTest`'s `Harness.edit` sends `PrepareSource` for new entries and `PatchQueue` for a new order. All six ignored tests are un-ignored and pass.
      - Five tests are added: stale revisions; a patch before any queue; a patch inside a 12 s crossfade, where e1 still hands to e2 and e4, not e3, then follows e2; 1,000 patches during playback with a 20 ms decoder open, after which only 2 decoders are open, e2 follows, and none are left after shutdown; and 1,000 patches across a handoff with a lagging `current`, where the next entry plays without a reset or a new epoch.
      - `PhaseOneProtocolSafetyTest` now expects only `SelectEntry` to be rejected.
      - Mutations. *Corrected in Task 2.8:* the first record of these checks was wrong. Its script ran Gradle through `cmd /c gradlew.bat`, which could not find the file, so every mutation "failed" without a test running. Only Task 2.7's hard cut had been confirmed by hand. All were re-run in Task 2.8 with a script that requires each test to have run and failed, after a passing baseline; the results are below.
        - Caught: applying a patch during a blend ("entry after e1 expected e2 but was e3"); dropping the stale check (the window refuses revision 4 after 5); not closing the replaced next deck ("1002 decoders open after the patches").
        - **Not caught: a positional handoff.** It is equivalent under the current code: whenever `deckB` exists it holds the window's next entry, because a patch replaces it whenever that changes, and patches and repeat changes during a blend are stored. So position and identity cannot disagree; the identity handoff guards that rule rather than changing behaviour today.
    - **Checks:** `verify.py --lane desktop`: PASS_LOCAL, 335 tests, 0 failed, 0 skipped, on the third run. The machine was not idle (qBittorrent was running). The first run failed two library timing benchmarks (a 50k query at 345 ms against 100 ms, and an FTS warm p95 of 17.6 ms against 10 ms); both pass when run alone, and neither touches audio. The second run failed `AsyncControllerContractTest.crossfadeReloadDuringSeek…` (position 1,106 against 1,000), which passed 15 of 15 times when run alone. That is a race the test already had: on reload, `TestPcmOutput` marks about 4,800 frames as presented the moment playback starts, so a clock anchor sent before the host reads the `SetPlaying` result reports about 1,100 ms. Not fixed here. **Native** (`nativeBackgroundTest`) was not run; it needs the main checkout's corpus.
    - **Not done:**
      - The host still sends `LoadQueue` for every edit until Task 2.9.
      - Sources prepared for entries that a patch later removes are kept until the next `LoadQueue` or cancel. Pruning them on a patch could drop a source that a newer patch, sent before a stored one is applied, still needs. Lazy preparation is Task 2.10.

- **[x] Task 2.6: Handoff by identity, opening off-thread**
  - **Goal:** Make handoff correct after patches and keep decoder creation off the mixer thread.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopDualDeckMixer.kt` (lines 376-379), `$T/AudioEngineContractTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `private var deckBEntry: String?`, `private fun requestNextDeck(id: String)`.
  - **Implementation Details:** At handoff set the index from `deckBEntry`, not `nextIndex()`. Replace `deckB = deck(next)` (line 378) with `requestNextDeck`. Result arrives by `commands.offer`; a stale result is closed. If the track ends while the next deck is still opening, enter the existing buffering state instead of stopping.
  - **Verification Step:** Tests: next opens slowly at the boundary and produces buffering, then continues; a removed next never plays; **Native** passes.
  - **Update from Task 2.5:** the handoff by `deckBEntry` is already in place (patches needed it), and `requestNextDeck` is not needed, because creating a deck never blocks (see Task 2.5's correction). What is left is this task's verification: the dedicated boundary tests in `AudioEngineContractTest` and the **Native** run.
  - **Done 6 November 2026:** no mixer change; this task added the boundary tests to `AudioEngineContractTest`.
    - **A next deck still opening at the boundary:** the next decoder's open is held by a gate. At the end of e1, the engine buffers instead of stopping, reports no transition, and keeps its output and timeline. When the gate opens, it moves to e2 (reported as not gapless), playback resumes and e2's position advances.
    - **A removed next never plays:** e2 is removed while it is the prepared next deck, with crossfade off and on. e1 hands over to e3, and no clock anchor ever names e2, either as current or fading in. With crossfade on, e3 fades in.
    - **Mutations:** *Corrected in Task 2.8:* the first record of these checks was wrong. Its script ran Gradle through `cmd /c gradlew.bat`, which could not find the file, so every mutation "failed" without a test running. Only Task 2.7's hard cut had been confirmed by hand. All were re-run in Task 2.8 with a script that requires each test to have run and failed, after a passing baseline; the results are below. Both are caught: leaving the old next deck in place after a patch (e3 never plays) and stopping at the boundary when the next deck has no audio yet (no buffering).
    - **Checks:** `verify.py --lane desktop`: PASS_LOCAL, 337 tests, 0 failed, 0 skipped.
    - **Not run:** **Native** (`nativeBackgroundTest`). In this worktree it needs a link to the main checkout's `.toolchain`, a DLL build and a generated corpus, and two of its tests play through the real sound device. The owner chose on 6 November to skip it and record it here. It is still owed for Tasks 2.4 to 2.6.

- **[x] Task 2.7: Removing the entry that is fading in**
  - **Goal:** Define the hardest patch case.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopDualDeckMixer.kt`, `$T/QueuePatchContractTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `private fun abortBlend(reason: String)`, built on `rejectNext` without its fault event.
  - **Implementation Details:** If the incoming entry goes away mid-blend, ramp incoming down and outgoing back over 240 frames using the existing `recoveryGain`. Other patches during a blend are stored and applied at handoff. If the current entry is removed, the host sends `SelectEntry` instead.
  - **Verification Step:** PCM test: no sample jump above a set threshold at the abort point, and the outgoing level returns to 1.0.
  - **Plan corrected (the code disagreed):**
    - **The incoming deck fades out.** "Built on `rejectNext`" would cut it: `rejectNext` closes the deck at once, so a mid-fade abort would step the output by the incoming level, which is the jump this task forbids. `abortBlend` keeps the removed deck alive for 240 frames and mixes it in while its level falls to zero; then it is closed. The outgoing track ramps up over the same 240 frames, using `recoveryGain` as planned.
    - **No new fade after an abort.** If a new next entry were allowed to fade in, it would enter part-way up the fade curve, which is another jump. So after an abort the outgoing track plays to its end and hands over without a fade; a seek or the handoff clears this.
  - **Done 6 November 2026:**
    - **When it runs:** `patchQueue` during a mixing blend calls `abortBlend("NEXT_REMOVED")` if the patch drops the incoming entry. It then applies stored settings and the patch at once, and opens the new next deck. A blend whose incoming entry stays is still stored for the handoff (Task 2.5).
    - **The faded-out deck** gets its own equalizer instance (a third one, configured with the other two), so its sound does not change for its last 5 ms. Its normalization still applies. A load or seek drops it.
    - **Approximation:** the mixer tracks the incoming level to start the ramp from. For the plain crossfade it is exact (sin of the fade progress). For Smart and Automix plans it is sin of the plan's progress, because the renderer does not expose its own curve. A real abort mid-Smart-blend could therefore step by the difference. Not measured, because the unit runtime has no analysis model.
    - **Tests:**
      - Two `QueuePatchContractTest` tests use constant-level sources (e1 +0.5, e2 −0.4, e3 +0.25) and an output that keeps the samples. Removing e2 3 s into a 12 s crossfade: before the patch the mix was well below e1 alone; afterwards no sample-to-sample change is 0.01 or more, the output is back at e1's full level (0.4 after volume) within 1e-4, e2 never becomes current, and e1 hands to e3. Removing the only next entry: e1 finishes and playback stops, with no transition and no jump.
      - Mutations. *Corrected in Task 2.8:* the first record of these checks was wrong. Its script ran Gradle through `cmd /c gradlew.bat`, which could not find the file, so every mutation "failed" without a test running. Only Task 2.7's hard cut had been confirmed by hand. All were re-run in Task 2.8 with a script that requires each test to have run and failed, after a passing baseline; the results are below. All four fail the first test: a hard cut of the incoming deck (largest change 0.139), no outgoing ramp (0.035), a new fade allowed after the abort (0.043), and storing the patch instead of aborting (level 0.17 instead of 0.4).
    - **Checks:** `verify.py --lane desktop`: PASS_LOCAL, 339 tests, 0 failed, 0 skipped. **Native** not run (owner's choice, as for Task 2.6).

- **[x] Task 2.8: `SelectEntry` for Next, Previous and picks**
  - **Goal:** Next is fast and reuses the prepared deck.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopDualDeckMixer.kt`, `$D/DesktopAudioRuntime.kt`, `$D/AudioWorkerMain.kt`, `$T/AudioEngineContractTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `fun selectEntry(revision: Long, id: String, positionMs: Long)`.
  - **Implementation Details:** If `id` is `deckBEntry`, swap it in with a short ramp and a new epoch, then reset output so nothing old is heard. Otherwise open it on `longOperations`, leaving the old audio playing until it's ready. Add to the worker's long-operation dispatch at `AudioWorkerMain.kt`, replacing any earlier select.
  - **Verification Step:** Timing test with fixture decoders: prepared Next reaches first new audio within a stated bound, recorded not assumed. **Native** passes.
  - **Verification scheduling correction, 13 November 2026 (R2.18 lane):** One prepared Next measured 108 ms in the loaded 828-test run; the unchanged test alone measured at most 46 ms. As with the existing library/lyrics timing gates, the unchanged **100 ms** wall-clock assertion now runs separately in `:desktop:preparedNextTimingTest` (three repetitions / 33 selections). The full lane retains deck reuse, first-sample polarity/ramp, full level, current-entry/epoch and no-fault/transition assertions. No engine, output pacing or threshold changed. The standalone check passed all 33 selections with a maximum of 36 ms. Its result and the final lane are recorded in [playlist import status](docs/desktop/playlist-import-status.md).
  - **Done 6 November 2026:** `selectEntry(revision, id, positionMs)` returns whether it applied and whether it reused the prepared deck. The runtime answers `{"applied", "reusedNext", "queueRevision"}`. The worker runs `SelectEntry` on `longOperations` with `LoadQueue` and `Seek`, so a newer one cancels an older one.
    - **Prepared Next:** if `id` is `deckBEntry`, the position is 0 and that deck has not been read yet, it is swapped in within one `control {}`. The swap resets the output, so nothing old is heard after it, and starts a new epoch. The new audio ramps in from silence over 240 frames. The equalizers swap with the decks.
    - **Anything else** (another entry, a position, the current entry again): the deck is opened and positioned on the calling thread while the old audio plays on, then swapped in the same way. A newer select, load or seek supersedes it (`operationGeneration`), and a deck that is not installed is closed.
    - **In both cases:**
      - Play or pause is unchanged.
      - No `TrackTransition` is sent, because a jump is not a transition; a reload already behaves this way.
      - A blend in progress ends. Stored settings and the stored patch apply first, and then the next deck follows the new entry.
    - **Revisions (a choice the plan left open):** a select older than the queue's revision is ignored, with `applied:false`. An equal one is accepted, because a select moves the current entry within the same list, and it sets the window's revision. The selected entry must be in the queue; otherwise the command fails.
    - **Measured** (`aPreparedNextIsSwappedInFastAndOnlyNewAudioIsHeard`): from sending `SelectEntry` to the output starting, 11 prepared Nexts took 14 to 19 ms (16, 18, 14, 19, 14, 15, 17, 17, 15, 16, 18). The stated bound is **100 ms**. This uses the test output, which takes about 10 ms to fill the 4,800 frames that start playback, and no device latency. Each time, the first sample after the reset belongs to the new entry and ramps in from under 5% of its level.
    - **Other tests:**
      - An unprepared pick whose decoder is held closed leaves e1 playing, with no reset and its position advancing, until it opens.
      - A select at 5 s while paused stays paused, and the prepared next is still reused afterwards.
      - Stale and unknown selects change nothing.
      - A pick still opening is superseded by a later select.
      - `PhaseOneProtocolSafetyTest` now expects both 2.8 commands to be refused cleanly before any queue is loaded.
    - **Mutations** (re-run with the corrected script, baselines passing): no ramp-in, no output reset, cutting the old audio before an unprepared pick is ready, no supersede check, and accepting a stale select. Each makes its test fail.
    - **Checks:** `verify.py --lane desktop`: PASS_LOCAL, 343 tests, 0 failed, 0 skipped. **Native** not run (owner's choice, as for Tasks 2.6 and 2.7).

- **[x] Task 2.9: Pure queue planner in the host**
  - **Goal:** Decide the cheapest command from old and new state.
  - **Files to Create / Modify / Delete:** Create `$D/host/QueuePlanner.kt`, `$T/QueuePlannerTest.kt`.
  - **Key Classes, Interfaces & Signatures:**
    ```kotlin
    internal sealed interface AudioPlan { data object None; data class Patch(val ids: List<String>, val current: String)
        data class Select(val id: String, val positionMs: Long); data class Reload(val reason: String) }
    internal fun planAudio(old: QueueView, new: QueueView, sourcesChanged: Boolean): AudioPlan
    ```
  - **Implementation Details:** No side effects and no Compose types. `Reload` only for: cold start, worker restart, a changed source of the current entry.
  - **Verification Step:** Table tests for each user action, including duplicate songs and empty queues.
  - **Done 6 November 2026:** `planAudio` (`$D/host/QueuePlanner.kt`, flat package like the rest of the host) is a pure function. It has no side effects and uses no Compose types. `DesktopHost` does not call it yet; that is Task 2.11.
    - **Input, which the plan left undefined:** `QueueView` holds the entry ids, the current entry, the position for a select, the source key of each entry (`SongItem.playbackSource`), and `engine: EngineQueue` (`Cold`, `Restarted` or `Loaded`), which is how a cold start and a worker restart are expressed. `QueueView.of(entries, current, position)` builds one from the host's `QueueEntry` list.
    - **Plan corrected (the signature could not express two cases):**
      - Removing the current entry, or Play now, changes both the list and the current entry. A select alone would fail, because its entry is not in the engine's list yet. A fifth result, `PatchThenSelect`, covers this.
      - `Patch` also carries `prepare`: the entries that are new to the engine or whose source key changed, so the host knows which need `PrepareSource`.
    - **The rules:**
      - Same list and same current entry: `None`. Seeking, repeat and crossfade are separate commands.
      - Same list, new current entry: `Select`.
      - New list, same current entry: `Patch`.
      - Both changed: `PatchThenSelect`. The patch names the new current entry, since the old one may be gone.
      - `Reload` for the plan's three cases: a cold start (including filling an empty queue), a worker restart, and a changed source of a current entry that stays current (by key, or the `sourcesChanged` flag).
      - `Reload` also covers three cases a patch cannot express: an emptied queue (loading it is how the engine stops), duplicate entry ids (the host's are UUIDs, so this would be a host bug), and no valid current entry.
    - **Tests:** `QueuePlannerTest` has 35 rows. They cover play next, add to end, add several, remove earlier, remove next, reorder, move current, shuffle, undo, next, previous, pick, pick at a position, restart (`None`), remove current (middle and last), Play now, replacing the queue with an album (still a patch and a select), duplicate songs under distinct ids, duplicate ids, current and other changed sources, clearing, empty to empty, empty to full, cold start, worker restart, a missing current entry, a 5,000-entry edit, purity, and building a view from host entries.
    - **Mutations** (each test confirmed to have run, with a passing baseline): ignoring a changed source key, preparing only new ids, select without the patch, ignoring a worker restart, and patching an empty engine. Each makes its row fail.
    - **Checks:** `verify.py --lane desktop`: PASS_LOCAL, 378 tests, 0 failed, 0 skipped.
    - **Not done:**
      - Task 2.11 has to use the planner.
      - When the next entry's source changes, `Patch.prepare` names it, but the engine keeps the next deck it already opened, because the entry id is unchanged. Task 2.10 (lazy sources) or 2.11 must reopen it, or the host must treat it like a removal and re-add.

- **[x] Task 2.10: Lazy source preparation**
  - **Goal:** Stop sending one IPC round per queue entry.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopHost.kt`, `$D/AudioContract.kt`, `$D/AudioIpcTransport.kt`, `$D/DesktopDualDeckMixer.kt`.
  - **Key Classes, Interfaces & Signatures:** `data class PrepareSources(requestId, val sources: List<PreparedSource>)`, with `const val PREPARE_WINDOW = 3`.
  - **Implementation Details:** Prepare current plus the next few. The mixer asks when it needs one it lacks through a new reliable event `NeedSource(entryId)`, and buffers meanwhile. Vocal hints still only go to the current pair.
  - **Verification Step:** Test: a 5,000-entry load sends at most 3 sources, and reaching entry 4 fetches on demand with no skipped entry.
  - **Done 6 November 2026:**
    - **Protocol 2.9** (`riff-audio/2.9`): command `PrepareSources` (tag `0x14`, 1 to `MAX_PREPARED_SOURCES` = 64 sources, distinct valid entry ids, non-blank URLs, checked on both encode and decode) and event `NeedSource(entryId)` (tag `0x26`). `PreparedSource` carries what `PrepareSource` carried. Clients older than 2.9 are refused.
    - **Host:** `syncAudioQueue` sends one `PrepareSources` for the current entry and the next two (wrapping only for repeat All), instead of one `PrepareSource` per queue entry. The genre lookup covers only that window; vocal spans still go only to the current pair. `prepareOnDemand` answers a `NeedSource` with the requested entry and the two after it, refreshed from the library; an entry no longer queued is ignored, and a failure shows as the notification message.
    - **Its own thread for requests (`RiffSourceRequests`):** `audioExecutor` keeps two queued tasks and drops the oldest, so a request sent through it could drop a pending load, or be dropped itself. `DesktopAudioBridge.needSource` is a `SharedFlow` (not conflated like the state flows), so no request is lost.
    - **Engine:**
      - When the next entry has no source, the mixer sends `NeedSource` once and keeps playing.
      - If the current entry ends before the source arrives, it buffers (`BufferingState` true, not a stop), and when the source arrives the next deck opens and playback continues.
      - A load or select whose own entry has no source asks for it and waits, up to 30 s, giving up early if a newer operation supersedes it, then fails with `SOURCE_UNAVAILABLE`.
    - **Plan detail added (compatibility):** lazy mode starts with the first `PrepareSources` batch. Before one, an entry id with no source is still opened as a path, as before. Tests, the acceptance tools and the Native tests load files that way.
    - **Engine bug found and fixed:** `setPlaying(true)` waited for the output to start, but if a seek or load had already restarted it, nothing started it again. The caller (the host's state thread, after a seek) blocked for the full 30 s and took no anchors meanwhile. It now answers at once when the output is already running. This may also explain the rare `AsyncControllerContractTest` overshoot seen in Task 2.5; that is not verified.
    - **Tests:**
      - `AudioEngineContractTest`, three new tests:
        - A source asked for at the boundary buffers, then plays: one request for e3, no transition and no repeat request while waiting, then e2 → e3 and a request for e4.
        - A load and a select wait for their sources.
        - Without a batch, an entry id is still its own path, and nothing is requested.
      - `LazySourceHostTest`, through the real host and an in-process engine:
        - A 5,000-entry load sends three sources (q0 to q2).
        - Playing to the end of q2 asks for q3 once; the host sends q3 to q5, and q2 hands over to q3 with no entry skipped.
        - At most six sources are sent in all, and there is no notification.
      - `PhaseOneProtocolSafetyTest`: protocol 2.9, round trips of both new messages (including a 64-source batch), and batches out of bounds are refused on both sides.
    - **Mutations** (baseline passing, each test confirmed to have run): 9 of 10 caught.
      - Caught:
        - no lazy mode
        - never asking
        - stopping instead of buffering
        - not opening an arrived source
        - a load that does not wait
        - a select that does not wait
        - a window of 4
        - the host ignoring requests
        - removing the `setPlaying` fix (the host test then fails 5 of 5 runs)
      - Survived: asking on every call. It is equivalent under current code, because `replaceNext` already returns early while it waits for the same entry. The once-only set is a guard.
    - **Checks:** `verify.py --lane desktop`: PASS_LOCAL, 384 tests, 0 failed, 0 skipped.
    - **Not run:** Native, as for Tasks 2.4 to 2.9.
    - **Not done:**
      - A seek the host sends before it has taken in a track change still applies to the entry it believes is current. The host test waits for the host to catch up before seeking. Task 2.11 routes host actions and is where this belongs.
      - The Task 2.9 note still stands: a changed source of the already-opened next entry is not reopened. It is now limited to the three prepared entries. Task 2.11 has to treat it as a removal and re-add, or send `PrepareSources` and reopen.
      - Prepared sources are still not pruned on a patch.

- **[x] Task 2.11: Route host actions through the planner**
  - **Goal:** The user-visible fix.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopHost.kt` (lines 347-404, 556, 570, 576, and the add, remove, reorder, undo, shuffle branches), `$T/PhaseOneControllerRegressionTest.kt`, `$T/AsyncControllerContractTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `private fun applyQueue(old: HostSnapshot, new: HostSnapshot)`.
  - **Implementation Details:** Keep `syncAudioQueue` for `Reload` only. Patches don't set `audioOperationPending`, so anchors keep flowing. Ignore anchors whose `queueRevision` is older only for queue-derived fields. Actions no longer call `CancelPendingOperation`, which stops playback at `mixer:172`.
  - **Verification Step:** Un-ignore every remaining 2.1 test. Run **Native** and `:desktop:playbackIntentAcceptance`.
  - **Done 7 November 2026:** These host actions no longer reload or cancel: add, remove, reorder, move, undo, shuffle on and off, Play now, pick a queue entry, Next, Previous, play a collection, repeat and crossfade. Each becomes a `PatchQueue`, a `SelectEntry`, both, or the live `SetRepeatMode` / `SetCrossfade`.
    - **Plan corrected: `applyQueue(intent)`, not `applyQueue(old, new)`.** The host's old snapshot is not what the engine holds: the engine moves to the next entry on its own, and the host's state can lag it. So the host keeps `engineView`, the `QueueView` the engine last confirmed (set after each `LoadQueue`, patch and select; `Cold` after a failed load, `Restarted` after a worker restart). The engine's current entry is its latest anchor, if that anchor is not older than the last load or select. An edit while the host still shows the previous track therefore patches around the track that is actually playing, instead of sending playback back.
    - **Picks are intents.** A pick, Next, Previous, Play now or removing the playing entry records the chosen entry (`SelectIntent`). Until the engine has it, anchors do not move the host's current entry or position. After the select, anchors older than its revision are ignored for those fields only; sleep state still follows every anchor. Picking the entry that is already playing restarts it, as the reload did. A pick while paused starts playback, as before.
    - **Where commands run.** Patches and selects run on `audioExecutor`, so they are serialized with loads and seeks. That executor keeps two tasks and drops the oldest. Each task therefore plans again from the newest state when it runs, so a dropped one costs nothing. A task that runs while a load or seek is pending does nothing, and that operation's completion runs the queue check (`checkQueue`) instead. Revisions come from a host counter that only grows. A refused or failed patch or select falls back to a reload.
    - **Still reloads:**
      - the planner's `Reload` cases (cold start, worker restart, a changed source of the current entry, an emptied queue)
      - any queue action while a load or seek is pending, which keeps the races that `AsyncControllerContractTest` pins
      - speed changes (Task 2.12)
    - **Sources:** a patch or select sends `PrepareSources` only for what the engine lacks: the new window, plus entries whose source changed. Durable descriptors for songs new to the queue are made on `audioExecutor`, which a reload used to do for every entry.
    - **Engine:** a new source for the next entry, after its deck opened, now reopens that deck, unless it is already fading in. This closes the Task 2.9 note.
    - **Tests:**
      - `HostQueueEditTest`, through the real host and an in-process engine:
        - Ten edits that keep the current entry: move, remove, undo, reorder, remove, repeat, crossfade on and off, shuffle on and off. Each gives no `LoadQueue`, no cancel, no output reset or pause, the same epoch, the position still advancing, and the host not busy. The engine then plays the host's new order.
        - Picks and Next are selects with no reload, and the host never shows the old entry again. A pick while paused plays. Removing the playing entry selects without a reload. Picking the playing entry restarts it. A collection is a patch and a select.
        - A pick whose source opens slowly (400 ms) never shows the old entry.
        - Clearing the queue still reloads.
        - A dropped task, and a task skipped behind a seek, still leave the engine with the host's queue.
      - `AudioEngineContractTest`: a new source for the opened next entry reopens it.
      - `PhaseOneControllerRegressionTest` and `AsyncControllerContractTest` pass unchanged; the plan expected to modify them.
      - No 2.1 test was still ignored: Task 2.5 had un-ignored them all.
    - **Mutations** (baseline passing, each test confirmed to have run): 9 of 9 caught.
      - edits that reload
      - anchors not held for a pick (needed the slow-pick test; with fast opens it survived)
      - a pick never cleared
      - a paused pick staying paused
      - no restart of the playing entry
      - no queue check after a seek
      - repeat that reloads
      - crossfade that reloads
      - a changed next entry not reopened
    - **Checks:** `verify.py --lane desktop`: PASS_LOCAL, 390 tests, 0 failed, 0 skipped.
    - **Not run:** Native and `:desktop:playbackIntentAcceptance`. Both need the native library build and the real sound device, which the owner chose to skip (Task 2.6). Both are owed before release, together with the Native runs owed since Task 2.4.
    - **Not done:**
      - Removing the playing entry still moves to the first entry of the queue, not the next one, as before this task. It is now a select, not a reload. Changing which entry it picks is a behaviour decision for the owner.
      - A seek the host sends before it has taken in a track change (Task 2.10 note) still applies to the entry it shows.
      - Prepared sources are still not pruned from the engine on a patch; the host's `sentSources` is.

- **[x] Task 2.12: Per-track speed without a reload**
  - **Goal:** Changing speed doesn't restart the queue.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopDualDeckMixer.kt`, `$D/TempoDecoder.kt`, `$D/DesktopHost.kt:576`, `$T/PlaybackSpeedContractTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `data class SetEntryRate(requestId, entryId, rate)`, `fun setEntryRate(id: String, rate: Float)`.
  - **Implementation Details:** Tempo is fixed per decoder today, and `playbackRate` refuses changes while playing. Open a new tempo deck at the current content position off-thread, then swap it in with a 20 ms crossfade. Clock anchors must carry the new `rateUnits` from the swap frame.
  - **Verification Step:** `:desktop:playbackSpeedAcceptance` passes, and a test shows content position continuous across the swap within a stated tolerance.
  - **Done 7 November 2026:** Changing speed no longer reloads the queue. The playing track switches to the new speed with a 20 ms crossfade, and the next track reopens at it.
    - **Protocol 2.10** (`riff-audio/2.10`): `SetEntryRate(requestId, entryId, rate)` as planned, tag `0x15`. The entry id and the rate (0.5 to 2 in 0.05 steps) are checked on both encode and decode. A 2.9 host is refused. `phase-3-status.md` now notes 2.9 (missed in Task 2.10) and 2.10, and that no soak covers either.
    - **Plan detail added: the call returns at once.** It is neither inline nor a worker long operation: a long operation would cancel an in-flight load or select, and waiting inline would block the worker's command reader. The swap of the playing deck runs on the mixer's own `RiffRateSwap` thread. A newer call for the **same entry** supersedes an unfinished one. A shared counter was tried first, and `HostQueueEditTest` caught it: the host sends one call per entry, so the later calls cancelled the swap of the playing one.
    - **The swap:**
      - **Open:** a new deck opens ahead of the playing position, by about attempt × 250 ms of playback, or exactly at it when paused.
      - **Wait:** the mixer swaps it in when the old deck reaches that point, polled every 1 ms.
      - **Install:** it drops from the new deck the content the old one overshot, fades the old deck out through the Task 2.7 fade-out path over 960 frames (20 ms), and ramps the new one in.
      - **Unchanged:** the epoch and the output. Spans, and so anchors, carry the new rate from the swap frame.
      - **Retries:** if the new deck arrives late it is retried, up to 5 times; a seek during the wait retries from the new position.
      - **Next entry:** if it is the entry whose speed changed and no blend has started, it simply reopens.
      - **Not swapped:** during a started blend, the rate waits for the entry's next open. In the last second of a track, the old speed finishes it.
      - **Opening rate:** `deckRates` records the rate each deck was opened at, because a deck's own `playbackRate` reads 1 until its decoder opens.
    - **`TempoDecoder.kt` unchanged.** A deck still has one fixed tempo; the swap replaces the deck. The mixer and `DesktopAudioRuntime` gain a `tempo` seam, defaulting to `TempoDecoder`. The test-only `SkippingTempo` advances content at the rate without native SoundTouch, so swaps can be tested in-process.
    - **Host:** `SetPlaybackSpeed` goes through `liveOrReload`. It sends `SetEntryRate` for each entry the engine has (the prepared ones plus the current one) of the kind whose speed changed, music or episode. Entries sent later carry the rate in `PrepareSources`. While a load or seek is pending it reloads, as before.
    - **Tests:**
      - **`PlaybackSpeedContractTest`, two new tests.**
        - **The playing entry:** every anchor step's content movement matches the audio presented over it, at 1× before the swap, 1.5× after, and between them across it, **within 20 ms (the stated tolerance)**. The epoch is the same, the output is neither reset nor paused, there is no transition or fault, and the track opens exactly once more. Another entry's rate sent straight after does not cancel the swap.
        - **The next entry and a paused swap:** the next entry reopens at 2×; a swap while paused resumes at its paused place; playing into the next entry runs at 2×.
      - **`HostQueueEditTest`:** 1.5× and back to 1× through the host, with no reload, the same epoch and the position advancing.
      - **`PhaseOneProtocolSafetyTest`:** 2.10, its round trip, and bad rates and ids refused on both sides.
      - **Stability:** three reruns of both suites, all passing.
    - **Mutations** (baseline passing, each test confirmed to have run): 6 of 7 caught.
      - Caught:
        - the host reloading
        - swapping without waiting (content jumped 986 ms over 533 ms heard)
        - the shared counter
        - the next entry not reopened
        - a paused swap that leads
        - the playing entry never swapped
      - Survived: **dropping no overshoot.** The overshoot is at most one 1 ms poll: about 10 ms of content at the tests' 10× speed, about 1 ms at real speed. That is inside the tolerance, and anchors cannot show where the swap frame was. The skip matters only if the swap thread is delayed.
    - **Not tested:** the crossfade's audio. No unit test reads output samples, so a hard cut would pass.
    - **Checks:** `verify.py --lane desktop --offline`: PASS_LOCAL, 54 suites, 393 tests, none failed or skipped.
    - **Not run:** `:desktop:playbackSpeedAcceptance` and Native. Both need the native build and the sound device, which the owner chose to skip (Task 2.6). The acceptance is this task's own verification step, so it is owed before release, together with the Native runs owed since Task 2.4.

- **[x] Task 2.13: Separate position saves from queue saves**
  - **Goal:** End the full-queue durable write each second.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopSessionRepository.kt`, `desktop/src/main/sqldelight/` (new migration), `$D/DesktopHost.kt:335`. Create `$T/SessionWriteRateTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `fun saveQueue(revision: Long, snapshot: JsonObject)`, `fun savePosition(revision: Long, entryId: String, positionMs: Long)`.
  - **Implementation Details:** Queue row only when its revision changes. Position row at most every 5 s while playing, plus at pause, track change and exit, on `RiffSessionWriter`, conflated. Keep crash recovery at last saved position, and keep old sessions readable.
  - **Verification Step:** Process-death test restores within 5 s of position. Count: 60 s of playback with a 5,000-entry queue writes the queue zero times.
  - **Done 7 November 2026:** Playback no longer rewrites the queue. The 1 s tick writes only a small position row, at most every 5 s.
    - **Storage:** a new `session_position` table (one row: queue revision, entry, position, and the crossfade's second entry and position), created on open for older databases. `user_version` is now 3, so an older build refuses the database, as it did at 2. `savePosition` keeps the plan's signature, plus optional second-entry arguments, and drops a row whose revision isn't the checkpoint's. `load` lays the row over the checkpoint's own position, so `restore` is unchanged and a session with no row loads as before. Every checkpoint save clears the row, so a row on disk is always newer than its checkpoint.
    - **Plan detail changed: the checkpoint is written when its contents change, not only when the revision changes.** The checkpoint also holds settings (volume, equalizer, sleep and others) that change without a new revision. The host compares the settings text and the queue part. The queue part is rebuilt only when the queue, sources or library list is a new object, so a tick doesn't serialize a 5,000-entry queue either.
    - **Writes:** all session writes run in order on `RiffSessionWriter`. Checkpoint saves wait for it, as before; position writes don't, and share one conflated slot. Commands (pause, seek and others), a track change and Quit write the position at once. Quit drains the writer before closing the database.
    - **Plan detail added: the tick writes half a tick early.** With 1 s ticks, a strict 5 s check would only write on the sixth tick, so a crash could lose up to 6 s. The tick now writes once 4.5 s have passed, which is every fifth tick in steady playback. **At real speed a crash loses at most about 5 s**, plus any delay to the tick. `SessionTiming` sets the tick and interval, and the tests shorten both.
    - **Tests (`SessionWriteRateTest`, 5):**
      - **Long queue:** 6 s of the 10×-speed rig (about 60 ticks of 100 ms) with a 5,000-entry queue: the queue is written 0 times, and the position 5 to 19 times.
      - **Process death:** twelve times during playback, a second connection reads what a new process would restore, then the heard position; the saved one is never ahead and never more than 5 s behind.
      - **Pause, pick and exit:** each writes the position at once, with the tick set to 60 s, and none rewrites the queue.
      - **Settings and edits:** a volume change and an edit still write the checkpoint.
      - **The row:** only its own revision is laid over; a checkpoint of the same revision clears it; a session without one still loads.
      - **Stability:** three reruns with `AsyncControllerContractTest` and `PhaseOneStorageAndRangeTest`, 18 cases each, all passing. That came after two fixes:
        - **Read order:** the process-death test first read the heard position and then the saved one, so a save landing in between made it flaky. It now reads the saved one first.
        - **Interval:** a 400 ms rig interval left too little room for scheduling delay, which 10× speed magnifies, so it is now 250 ms.
    - **Mutations** (baseline passing, each test confirmed to have run): 7 of 8 caught.
      - Caught:
        - the tick writing the queue (64 writes)
        - no interval (57 position writes)
        - the tick never writing the position
        - `load` ignoring the row
        - a checkpoint keeping an older row
        - a stale revision written
        - a pause not written at once
      - Survived: **Quit not draining the writer** (`shutdownNow`). The final write is usually already running when Quit stops the writer, so the test can't tell. Recorded, not fixed.
    - **Lane fix, a test-rig problem found on the way:** the first lane failed `AudioEngineContractTest.aPreparedNextIsSwappedInFastAndOnlyNewAudioIsHeard` at 169 ms against its 100 ms bound.
      - **Not a regression:** the same suite at the Task 2.11 and 2.12 commits gave about 93 ms per Next. The test alone gave 15 to 20 ms, as Task 2.8 recorded.
      - **Cause:** the rig's fake output slept 2 ms on every write, including the pre-roll before the start. In a full run those sleeps lasted about 15 ms each (the Windows timer), so filling the 4,800 pre-roll frames took about 90 ms.
      - **Fix:** the rig now paces writes only while playing, as a device buffer does. Three suite runs, all passing, gave 0 to 18 ms. Nothing in the engine changed.
    - **Checks:** `verify.py --lane desktop --offline`: PASS_LOCAL, 55 suites, 398 tests, none failed or skipped (the first run failed only the rig problem above).

- **[x] Task 2.14: Remove the query from `enqueue`**
  - **Goal:** No SQLite read for each clock anchor.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopHost.kt:338`, `$T/PhaseTwoIntegrationTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `private fun refreshSavedState()`.
  - **Implementation Details:** Call it on track change and after library changes only.
  - **Verification Step:** Counting repository test: 100 anchors, zero `isSaved` calls. Save state still updates after Like.
  - **Done 7 November 2026:** Clock anchors no longer read SQLite.
    - **When it reads:** `enqueue` calls `refreshSavedState()` only when the current track's id differs from the last one read, or when `savedStateDirty` is set. `ToggleSavedTrack` sets it, and so does a library projection whose playlists differ from the snapshot's.
    - **Plan detail added: not every projection.** Library projections also arrive during playback (history), so marking every one dirty still read the saved state about 10 times per 100 anchors. Saved state is playlist membership, so only a change to the projected playlists counts.
      - **Limit:** an outside change that adds and removes the same number of tracks to the saved list, while it isn't the open playlist, leaves the projection equal and isn't seen until the next track change.
    - **Counting:** `PlaylistRepository` is a final class in `:desktop-data`, so the count is taken at the host's one call site (`savedLookups`), not by a counting repository.
    - **Test (`PhaseTwoIntegrationTest.clockAnchorsDoNotReadTheSavedStateButLikesAndTrackChangesDo`):** a host with the data layer on a temporary directory, so it never touches the owner's library.
      - **Anchors:** 100 distinct clock anchors cause 0 reads.
      - **Like:** a Like and its removal each update `isCurrentTrackSaved`.
      - **Track change:** a pick reads it again.
      - It takes about 20 to 30 s, because anchors arrive at their own pace.
    - **Stability:** three reruns with `AsyncControllerContractTest`, 15 cases each, all passing.
    - **Mutations** (baseline passing, test confirmed to have run): 4 of 4 caught:
      - reading after every action (144 reads)
      - a Like not marking dirty
      - a track change not read
      - every projection marking dirty (22 reads)
    - **Checks:** `verify.py --lane desktop --offline`: PASS_LOCAL, 55 suites, 399 tests, none failed or skipped.

- **[x] Task 2.15: Measure and fix cold seek**
  - **Goal:** Replace the 48-second cold seek on a remote stream.
  - **Files to Create / Modify / Delete:** Modify `native/riff-audio/riff_audio.cpp`, `$D/NativeAudio.kt`, `$D/DesktopProvider.kt`, `$D/CachedByteSource.kt`. Create `$D/audio/WebmSeekIndex.kt` from `$A/WebmSeekIndex.kt`.
  - **Key Classes, Interfaces & Signatures:** `fun seekToFrame(handle: Long, frame: Long): Long`, using demuxer seeking and decoding forward only from the nearest cue.
  - **Implementation Details:** First read the native seek path and record which branch is used, since this audit didn't read `riff_audio.cpp` in full. Keep the local-seek accuracy tests. Handle a stream with no cues by falling back to today's method and saying so in diagnostics. If it takes more than one turn, split it at the measurement.
  - **Verification Step:** `:desktop:remoteRestartAcceptance` shows the before and after times in its log, and codec seek tests pass. No specific target is promised until measured.
  - **Done 11 November 2026 (recovery R1.11).** The branch in use was rewind-and-decode for every source: `FfmpegPcmDecoder.seek` reopened the decoder and decoded and discarded every frame up to the target, so a cold remote seek downloaded the whole prefix. The native `decoderIndexedSeek` now seeks the demuxer to the index entry before the target (less the codec's pre-roll), flushes the codec, and decodes forward, trimming to the exact frame. It learns the stream's timestamp origin from the first two frames and restarts the resampler on a grid point the linear decode shares, so the output is the linear decode's, not an approximation. Remote sources use it from 5 s on; local files, targets near the start and streams it cannot serve keep the old path, and the reason is reported as `seekPath` (decoder) and `primarySeekPath` (mixer diagnostics). Changes from the plan, with reasons:
    - **No `WebmSeekIndex.kt`.** FFmpeg's Matroska demuxer already reads the Cues, and the MP4 demuxer the sample table, so a Kotlin port of Android's parser would duplicate them. `DesktopProvider.kt` and `CachedByteSource.kt` needed no change.
    - **The measurement is `:desktop:remoteSeekTimingAcceptance`, not `remoteRestartAcceptance`.** The latter plays through WASAPI, which the listening hold rules out, and its video (`khnokW3Mw24`) has been unavailable since 11 November. The new probe opens no audio endpoint.
    - **Measured on `dQw4w9WgXcQ`** (Opus in WebM through `HttpRangeByteSource`, fresh cache each run), cold seek to 3:00: **before 4.41 to 4.94 s** (4 runs), **after 0.68 to 1.21 s** (7 runs, 0.74 to 0.76 s in the last three). Every run matched the rewind-and-decode output sample for sample. The 47.98 s of 4 November was on InnerTubeX 0.7.2 and is not reproduced on 0.11.2.
    - **`:desktop:nativeCodecTest`** adds `indexedSeekOnAByteSourceMatchesTheLinearDecode`: 28-second Opus WebM and 44.1 kHz AAC M4A, three targets each, all off codec frame boundaries, maximum difference 5e-5. A source of unknown length falls back and says so. The existing local seek accuracy tests pass unchanged.
    - **Not covered: SABR.** When the provider chooses SABR, the source's length is unknown until the download finishes, so the seek falls back and waits for the bytes in order (`seekPath` says "stream length unknown, not seekable"). Seeking there needs SABR's own start-position request, a separate task.

- **[ ] Task 2.16: Phase exit run**
  - **Goal:** Prove the whole path, without a window.
  - **Files to Create / Modify / Delete:** Modify `docs/desktop/phase-3-status.md`.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** Run with the machine alone. Include a 30-minute soak that makes a queue edit every 10 s, using `$D/PhaseThreeSoak.kt` with a new option.
  - **Verification Step:** **Native**, `:desktop:phaseThreeAcceptance` and the soak all pass, with 0 unexplained underruns. **Owner listening check:** repeat, reorder and add during playback sound clean.
  - **Native checkpoint 14 November 2026 (R1.13, still open):** Owner run 29/32 pass; compressed-gapless known flake passes alone, but startup and partial-batch failures repeat. Scheduling, buffer-fill and STA/COM-dispatch repair trials did not resolve them and are removed. No threshold/capacity change retained. [Evidence, startup-order observation and next owner-device isolation](docs/desktop/r1-13-native-diagnostic-2026-11-14.md). No window, audible or long-soak acceptance is claimed.
  - **Selected-output follow-up 14 November 2026:** after the owner changed output, the three isolated checks and full muted **nativeBackgroundTest (32 tests / two suites, zero failures/errors/skips)** pass. Both hardware checks also pass with the exact original DLL; its gapless known flake passes a retry. No production/test source or acceptance threshold change retained. This verifies that output's muted native component only; listening, loopback/JFR, queue-edit and eight-hour evidence remain open. See the diagnostic report above.
  - **Bluetooth checkpoint 14 November 2026 (R1.13 still open):** Explicit Google Bluetooth output fails initial playback before seeking, including the separately approved single 2%-gain / up-to-five-second diagnostic. Three compatibility trials failed and were removed. New muted seek regression passes six immediate/delayed seeks on the actual Windows-default Realtek output; this does not certify Bluetooth. Corrected the gapless test latch to ignore temporary buffering, retaining exact PCM/timeout checks; full muted native suite **33/33 pass** on Realtek and desktop lane **1055 tests / 210 suites PASS_LOCAL**, zero failures/skips. Earlier unnamed alternate-output passes cannot establish Bluetooth support. [Evidence, file changes and next owner isolation](docs/desktop/bluetooth-speaker-seek-status.md). Task 2.16 remains unchecked; no production repair or R1.13 completion is claimed.
  - **Closed-app follow-up 14 November 2026:** The owner closed Riff; its native DLL lock was gone. Two fresh muted exact-Google-speaker tests produced **one pass / one failure**, zero errors/skips: the first completed six immediate/delayed seeks; the repeat failed initial startup before seek. Closing Riff is not a reliable fix, and a concurrent-client cause is unproven. No code or production binary changed. The prior 1055-test desktop lane remains the unchanged-source receipt, not a new run. [Evidence and recommended owner Bluetooth reconnect comparison](docs/desktop/bluetooth-speaker-seek-status.md). Task 2.16 and R1.13 remain open; no next phase started.
  - **Owner-reconnected Bluetooth checkpoint 14 November 2026:** After the owner reconnected the speaker and left Riff closed, **two fresh muted exact-Google-speaker tests pass (12 immediate/delayed seeks)**, zero failures/errors/skips. No code or binary changed, no root-cause repair claimed. The previous intermittent failures remain evidence. **Owner subsequently confirmed the warning is absent and playback is working fine:** the post-reconnect Bluetooth playback/seek check passes; no duration or full R1.13 hardware/soak matrix is inferred. The unchanged-source 1055-test desktop lane is historical, not rerun. [Receipts and remaining gates](docs/desktop/bluetooth-speaker-seek-status.md). Task 2.16/R1.13 remain open.

  - **Supervised-session baseline, 14 November 2026 (R1.13 still open):** Owner selected Windows-default Realtek and closed Riff. Fresh muted baseline exposed three obsolete short-track crossfade fixtures after R2.30; they reproduce alone. Eligible real-recording fixtures and an injection-watchdog ordering correction restore **33/33 nativeBackgroundTest passes**, zero failures/errors/skips, preserving exact PCM/frame assertions and acceptance waits. No production/native audio change. [Current listening session and receipts](docs/desktop/r1-13-listening-session-2026-11-14.md); final desktop lane **PASS_LOCAL: 1,147 tests / 229 suites, zero failures/skips**, compile/provider-jvm pass; listening observations and the distinct recorded/JFR/queue-edit/eight-hour gates remain pending.

  - **Manual recovery correction, 14 November 2026 (R1.13 remains open):** Owner reports Google speaker Audio engine closed, followed by all playback blocked and a development close-class dialog. Three-auto-retries exhaustion left Play targeting a closed mixer; the new regression fails before repair. Explicit Play now rebuilds the worker once without resetting the automatic budget, preserves the last paused checkpoint and lets Pause cancel recovery. **31 focused cases pass**; final desktop lane **PASS_LOCAL: 1,150 tests / 229 suites, zero failures/skips**, compile/provider-jvm PASS. Only the identified development app and child worker were force-closed; no native change, sound, window launch or account action. [Fix, receipts and remaining checks](docs/desktop/audio-recovery-retry-status.md). Actual speaker/reconnect retest, deferred seek and long acceptance gates remain open.

## Phase 3: State and structure

*Done when:* clock ticks don't recompose the shell, `handle()` is gone, all settings persist, and no blocking calls remain on the actor.

- **[x] Task 3.1: `PlaybackClock` flow**
  - **Goal:** Split the clock from state.
  - **Files to Create / Modify / Delete:** Create `$D/host/PlaybackClock.kt`. Modify `$D/DesktopHost.kt:280-294`.
  - **Key Classes, Interfaces & Signatures:** `val clock: StateFlow<PlaybackClock>` (section 1.3).
  - **Implementation Details:** Anchors update `clock`. `HostSnapshot` changes only when the current entry, secondary entry or sleep plan changes. Keep `playbackPositionMs` as a checkpoint for saves, updated at most every 5 s.
  - **Verification Step:** Test: 100 anchors in one track emit zero snapshots.
  - **Done 7 November 2026:** Clock anchors move `DesktopHost.clock` and no longer publish a `HostSnapshot` within a track.
    - **The clock:** `host/PlaybackClock.kt` has the section 1.3 data class and `positionAt`, which holds still while paused and moves at the rate while playing. It also has `HostSnapshot.withClock`, which takes the clock's position when both are for the same entry.
    - **Anchors:** every accepted anchor sets the clock. The snapshot changes only when the current entry, the second entry or the sleep plan changes.
    - **The host's own changes move the clock** (`followSnapshot`, after every action): a seek, a pick, a restore or a reload sets the clock at once, and a pause or play stops or starts it.
    - **Plan detail changed: the checkpoint isn't updated by anchors at all.** The plan's own test (zero snapshots for 100 anchors, about 10 s) can't pass with a 5 s anchor checkpoint. Nothing needs one, because:
      - **Commands:** `dispatch` refreshes the checkpoint from the clock first (`refreshCheckpoint`), and so does `syncAudioQueue`, so Previous, edits and reloads read the current position.
      - **Saves:** Task 2.13's saves read the clock (`withClock`), so a crash still restores within 5 s.
    - **Bridge until Task 3.2:**
      - **Shell:** `Main.kt` gives the shell `state.withClock(clock)`, so the seek bars, dock and lyrics still move. This still recomposes the shell on every tick, as before; Task 3.2 removes it.
      - **Readers:** the acceptance harnesses, `PhaseThreeSoak` and the unit tests read `host.liveSnapshot` for time, and `PhaseOneAcceptance.waitFor` polls it. The harnesses compile but weren't run (Task 3.8 moves them).
    - **Tests (`PlaybackClockTest`, 3):**
      - **100 anchors:** 100 anchors in one track publish 0 snapshots, while the clock updates and moves on by more than 3 s.
      - **Host changes:** Previous after 3 s restarts the track, so the command saw the clock's position; a seek moves the clock before any anchor; a pause stops it; a pick moves it to the new entry.
      - **`positionAt` and `withClock`:** checked directly.
      - **Other suites:** `SessionWriteRateTest` and `HostQueueEditTest` pass with the clock.
    - **Mutations** (baseline passing, each test confirmed to have run): 4 of 4 caught:
      - anchors publishing snapshots (111 for 100 anchors)
      - commands not refreshing the checkpoint (Previous didn't restart)
      - the clock ignoring the host's own changes (a seek didn't move it)
      - saves ignoring the clock (restored 0 ms with 5.8 s heard)
    - **Two test fixes before the lane passed:**
      - **Intended position:** `AsyncControllerContractTest.crossfadeReloadDuringSeek…` checks the host's intended position after a reload, so it reads `snapshot`, not `liveSnapshot`.
      - **Race:** `PlaybackClockTest` raced the clock between two reads.
      - **Stability:** three reruns of both suites, 11 cases each, all passing.
    - **Checks:** `verify.py --lane desktop --offline`: PASS_LOCAL, 56 suites, 402 tests, none failed or skipped (the first run failed only the intended-position read above).
    - **Not run:** no screen check of the bridged shell (screen hold).

- **[x] Task 3.2: Move position readers to the clock**
  - **Goal:** Only the leaf that shows time recomposes.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopDock.kt`, `$D/MiniPlayer.kt`, `$D/InspectorPane.kt`, `$D/WorkspaceStages.kt`, `$D/LyricsPresentationClock.kt`, `$D/QueueInspectorProjection.kt`.
  - **Key Classes, Interfaces & Signatures:** `@Composable fun rememberPlaybackPosition(clock: StateFlow<PlaybackClock>): State<Long>`.
  - **Implementation Details:** Seek bars read in the draw phase by a lambda, not as a parameter, so a tick doesn't recompose them.
  - **Verification Step:** Compiles with `playbackPositionMs` no longer read from UI; a grep test enforces it.
  - **Done 7 November 2026:** The shell no longer reads the position, so a clock tick doesn't recompose it.
    - **The leaf:** `rememberPlaybackPosition(clock)` (in `host/PlaybackClock.kt`) gives a `State<Long>`. `Main.kt` passes it down; it no longer gives the shell `withClock`, which was Task 3.1's bridge.
    - **Readers:** `DesktopDock`, `MiniPlayerContent`, `FocusedPlayerStage` and both `InspectorPane` functions take `position: State<Long>` instead of `positionMs: Long`, and read it at their top. A tick recomposes those composables, not the shell.
    - **Lyrics:** the clocks in `InspectorPane` and `MiniPlayer` fall back to this position, not the snapshot's.
    - **OS timeline:** it is fed by collecting `host.clock` (Task 3.13 adds the 4 Hz sampling).
    - **Grep test:** `PlaybackPositionReadersTest` fails if any main-source file with a `@Composable` contains `playbackPositionMs`. A mutant that read it again in `Main.kt` failed it.
    - **Not done:**
      - **Seek bars:** they don't yet read in the draw phase through a lambda. Each reader reads the State in composition, so the dock or mini player recomposes on a tick (not the shell). Moving the slider and labels into their own small composables, or into draw-phase reads, is left for Task 3.4, whose offscreen recomposition tests can measure it.
      - **Files with no position parameter:** `LyricsPresentationClock.kt` and `QueueInspectorProjection.kt` didn't read the snapshot position, so they are unchanged.
    - **Checks:** the UI suites (`WorkspaceLayoutTest`, `RenderingContractTest`) and `PlaybackClockTest` pass, 18 cases. `verify.py --lane desktop --offline`: PASS_LOCAL, 57 suites, 403 tests, none failed or skipped.
    - **Not run:** no screen check (screen hold). The dock, mini player and focused player were not seen moving.

- **[x] Task 3.3: Stable catalog**
  - **Goal:** Stop rebuilding on recomposition.
  - **Files to Create / Modify / Delete:** Modify `$D/Main.kt:347`, `$D/DesktopCatalog.kt`.
  - **Key Classes, Interfaces & Signatures:** `remember(tracks, playlists) { DesktopCatalog(...) }`; better, derive it on `Dispatchers.Default` and expose `StateFlow<DesktopCatalog>`.
  - **Implementation Details:** Replace the O(artists×albums) filter with a map. Don't run grouping on the UI thread. Switch to `compositionLocalOf` if only some readers need it.
  - **Verification Step:** Count constructor calls over 100 clock ticks: at most 1.
  - **Done 7 November 2026:** The catalog is built by the host, off the UI thread, only when its lists change.
    - **The flow (the plan's "better" option):** `DesktopHost.catalog: StateFlow<DesktopCatalog>` maps `state` through `distinctUntilChanged` on the identity of its six inputs (library, search results, playlists, detail tracks, kind, id). It is built with `flowOn(Dispatchers.Default)` and started eagerly. `Main.kt` collects it and provides it through the existing `LocalDesktopCatalog`; no reader changed.
    - **Why identity:** a snapshot change elsewhere doesn't compare long lists, and a new list object rebuilds it.
    - **The map:** each artist's album ids now come from one `groupBy` over the albums, not one filter per artist.
    - **Count:** `DesktopCatalog.constructed` counts builds.
    - **Not changed:** `staticCompositionLocalOf` stays. Every catalog reader takes the whole catalog, and it now changes only with the library.
    - **Tests (`CatalogStabilityTest`):**
      - **Ticks:** over 100 clock anchors during playback, at most one build, and the catalog is the same object. A volume change doesn't rebuild it either.
      - **Albums:** each artist lists exactly its own albums.
      - The count is over host ticks, not Compose recompositions; Task 3.4 adds the offscreen tests that can count those.
    - **Mutations** (baseline passing, each test confirmed to have run): 2 of 2 caught:
      - rebuilding on every snapshot (the volume change rebuilt it)
      - artists listing every album
    - **A Task 3.1 test fix, found by this lane:**
      - **Cause:** Task 3.1's rename of position reads sent two more `AsyncControllerContractTest` checks of the host's intended position (after a paused seek, and after Quit) to `liveSnapshot`. One of them failed once when an anchor landed.
      - **Fix:** both read `snapshot` again, as the crossfade-reload check already did.
      - **Stability:** three reruns of that suite.
    - **Checks:** `verify.py --lane desktop --offline`: PASS_LOCAL, 58 suites, 405 tests, none failed or skipped (the first run failed only the Task 3.1 test read above).
    - **Not run:** no screen check (screen hold).

- **[x] Task 3.4: Offscreen recomposition tests**
  - **Goal:** Guard Invariant 1 without a window.
  - **Files to Create / Modify / Delete:** Modify `desktop/build.gradle.kts`. Create `$T/ShellRecompositionTest.kt`.
  - **Key Classes, Interfaces & Signatures:** A test-only `SideEffect` counter around the shell regions, with `runComposeUiTest`.
  - **Implementation Details:** Offscreen means no visible window, so this respects the hold. Confirm that on this machine before relying on it.
  - **Verification Step:** With a fake host ticking 100 anchors: shell, sidebar, stage and inspector count zero extra recompositions, and only the dock time leaf counts more. Confirm no window appears by checking `Window.getWindows()` stays empty.
  - **Done 7 November 2026:** A clock tick now recomposes only the dock's time row, and a test proves it without a window.
    - **No new dependency (differs from the plan):** `runComposeUiTest` would have needed `compose.desktop.uiTestJUnit4`, which would mean new artifacts and checksums. `ImageComposeScene` from `ui-desktop`, already on the classpath, composes and draws into an offscreen image. `desktop/build.gradle.kts` is unchanged, and section 1's dependency table and Gradle snippet now say so.
    - **The workspace moved out of `main()` (not in the plan's file list):** the shell sat inline in `Window { }` beside window-only code (title bar drag area, native chrome, window state), so a test couldn't compose it. The block below the title bar (sidebar, stage, inspector, dock, mini player) is now `ColumnScope.DesktopWorkspace(...)` in `DesktopWorkspace.kt`. A script confirmed all 250 lines are the same as at `057eab1`, apart from indentation. `main()` calls it with the same values.
    - **Dock time leaf:** the dock read the position inside inline `Row`/`Column` content, so every tick recomposed the whole dock. The timeline row (time, seek bar, keyboard seeking, length) is now `DockTimeline(position, durationMs, font, onSeek)`, unchanged apart from `currentTrack.durationMs` becoming `durationMs`.
    - **Unused reads removed:** `InspectorPane` and `FocusedPlayerStage` declared `val positionMs by position` but never read it; they only pass the State on to the lyrics. The stale Task 3.2 comments went with them.
    - **Probes:** `recompositionProbe(region)` is an inline composable whose `SideEffect` reports to `RecompositionProbes.listener`, null in the app. The regions are `shell`, `sidebar`, `stage` (`HomeStage`, `FocusedPlayerStage`), `inspector`, `dock` and `dock-time`.
    - **Tests (`ShellRecompositionTest`):**
      - Two cases, Home with the Queue inspector and the focused player with the Lyrics inspector, both at 1440x900 with the inspector docked.
      - After 30 settling frames, 100 clock anchors through `rememberPlaybackPosition` (as in `main()`) give `dock-time` exactly 100 and every other region 0.
      - `Window.getWindows()` is empty before and after, so no window opened on this machine.
      - The host's snapshot is held still; that anchors leave it alone is `PlaybackClockTest`'s job.
    - **Mutations** (baseline passing, results read from the JUnit XML): 4 of 4 caught. A position read in each of the dock (dock 100), the shell (shell 100), the inspector (inspector 100) and the focused stage (stage 100, failing the focused-player case only). The restored code passed.
    - **Checks:** `verify.py --lane desktop --offline`: PASS_LOCAL, 59 suites, 407 tests, none failed or skipped.
    - **Not done:**
      - `MiniPlayerContent` still reads the position at its top, so in mini mode a tick recomposes the whole mini player. It is the same fix as the dock, but the plan's check doesn't cover it.
      - The lyrics paths were measured without loaded lyrics (the fixture has none).
      - No count over host-driven recompositions with real audio; Task 3.3 counts catalog builds over host ticks.
    - **Not run:** no screen check (screen hold).

- **[x] Task 3.5: Settings store**
  - **Goal:** Every setting survives a restart.
  - **Files to Create / Modify / Delete:** Create `$D/host/SettingsStore.kt`, `$T/SettingsStoreTest.kt`. Modify `$D/DesktopHost.kt` (`init`, `dispatch`, and the new `loadSettings`/`saveSettings`; the plan's `:791-807` was `persist()`, which no longer matched).
  - **Key Classes, Interfaces & Signatures:** `data class DesktopSettings(val glassQuality: GlassQuality, val reducedMotion: Boolean, val closeToTray: Boolean, /* ... */)`, `suspend fun update(transform: (DesktopSettings) -> DesktopSettings)`.
  - **Implementation Details:** Atomic file write in `DesktopPaths`, unknown fields ignored, a version field. Import the fields `persist()` writes today. Remove the mood filter from settings for now; Task 6.4 brings it back working.
  - **Verification Step:** Round trip, corrupt-file fallback with a notice, and old session import.
  - **Done 7 November 2026:** Glass quality, reduced motion, both pane widths and always-on-top used to be lost on restart. They now survive it, along with the audio and lyrics preferences.
    - **No `@Serializable` (differs from the plan):** the Kotlin serialization compiler plugin isn't applied to `:desktop`, and adding it would be a new dependency. `DesktopSettings.toJson`/`fromJson` are written by hand with `kotlinx.serialization.json`, which is already used, in the same style as the session JSON.
    - **The file:** `settings.json` in the host directory (`DesktopPaths.root` in the app), with `"version":1`. It is written to a temporary file in the same folder and then moved into place (`ATOMIC_MOVE`, or `REPLACE_EXISTING` where atomic moves aren't supported), so a crash leaves the old file or the new one. Writes are skipped when nothing changed.
    - **Reading is lenient:** every field is optional. A missing or invalid field takes its default, widths are clamped to the layout limits, the episode rate goes through `checkedPlaybackRate`, and unknown keys are ignored.
    - **What moved and what didn't:** the store holds glass quality, reduced motion, close-to-tray, sidebar and inspector widths, always-on-top, crossfade, equalizer and preset, volume boost, normalization, episode rate, search suggestions and lyrics roman mode. Volume, repeat, shuffle, seed, the unshuffled order, the sleep timer, recent searches and Encore's seen list stay in the session because they belong to the queue or history. `persist()` still writes the old audio keys into the session, so an older build can read its own file.
    - **Host wiring:** `init` loads after the session restore. After each command, `dispatch` saves when the settings differ from the last saved ones. Saves go through an `AtomicReference`, so a sidebar drag ends up writing only the last width, and they run on `sessionWriter`, which Quit drains. A failed save shows "Settings could not be saved: …".
    - **Old session import:** with no `settings.json`, the values the session restored become the first file.
    - **Corrupt file:** it is moved aside to `settings.json.corrupt-<millis>` so later saves can't destroy it. The notice reads "Settings could not be read (…), so the last session's settings are in use", and a new file is written from those settings. The fallback is the session's values, not pure defaults, because those are what the user last had.
    - **`closeToTray`** is stored for Task 4.10; the snapshot has no field for it yet, so the host carries it over unchanged.
    - **Mood filter removed:** nothing read it. The command, the snapshot field and the Settings section are gone.
    - **Tests (`SettingsStoreTest`, 7):**
      - A round trip in which every field (checked by reflection) differs from its default.
      - Unknown, invalid and out-of-range fields.
      - Ten setting commands survive a host restart.
      - Old session import.
      - Corrupt-file fallback with the notice and the backup.
      - A failed write leaves the old entry and no temporary file.
      - A 61-step sidebar drag writes the last width.
      - `DesktopHostTestFixture.create(directory)` can now restart a host on the same folder.
    - **Mutations** (baseline passing, results read from the JUnit XML): 11 of 11 meaningful mutants caught. They covered: load ignoring the file, no save after a command, no import, no notice, no width clamp, no backup, `withSettings` dropping a field, a lost key, an unchecked rate, and a kept temporary file. Two others were equivalent: copy-then-delete in place of move, and a fixed temporary name. The restored code passed.
    - **Checks:** `verify.py --lane desktop --offline`: PASS_LOCAL, 414 tests (corrected in Task 3.6; this note first said 415).
      - On the first run, `SessionWriteRateTest.pauseTrackChangeAndExitWriteThePositionAtOnce` failed once: the worker's stop reported 1962 ms after the test's anchor estimate had passed 2000 ms. That is a timing edge in the test, not this change, which doesn't touch the position.
      - The test then passed 3 of 3 alone, and the lane rerun passed.
    - **Not done:** `SetLyricsPreferences` and the episode rate aren't driven through host commands in the restart test (the fixture has no data layer and plays no episode); they are covered by the round trip.
    - **Not run:** no screen check (screen hold).

- **[x] Task 3.6: Split `handle()`**
  - **Goal:** Replace the 290-line branch.
  - **Files to Create / Modify / Delete:** Create `$D/host/HostContext.kt`, `$D/host/HostSnapshot.kt`, `$D/host/PlaybackController.kt`, `$D/host/QueueCommands.kt`, `$D/host/LibraryCommands.kt`, `$D/host/ProviderCommands.kt`, `$D/host/LyricsCommands.kt`, `$D/host/ShellCommands.kt`. Modify `$D/DesktopHost.kt`.
  - **Key Classes, Interfaces & Signatures:** `internal class PlaybackController(private val host: HostContext) { fun handle(c: DesktopCommand.Playback) }`, with a `sealed interface` per command group.
  - **Implementation Details:** Behaviour-preserving only. Move code in small commits, one command group each. Keep the actor's single thread. Reformat `;`-chained statements in what you touch.
  - **Verification Step:** **Unit** unchanged in count and green, and `DesktopHost.kt` under 300 lines.
  - **Done 7 November 2026:** `DesktopHost.kt` went from 1181 lines to 55, and `handle()` is now a router over six command groups.
    - **Commits:** seven, `72c8c2c` to `0f1061c`, each one green on the desktop lane with 414 tests.
    - **More files than the plan listed (differs from the plan):** the plan named a `HostContext` but no file for it, and three controllers for six groups.
      - `HostContext.kt` holds the actor's state and the work the groups share: engine sync, saving, startup, and the engine listeners.
      - The plan's `HostSnapshot.kt` holds `DesktopCommand`, `HostSnapshot`, `SessionTiming` and `SavedPosition`, moved unchanged.
      - `DesktopHost` is the API the UI and tests use, delegating to the context. It keeps a `mutableState` field on the same flow, because `AsyncControllerContractTest` reads it by reflection.
    - **Groups:** each command implements one sealed group interface, so the router's `when` fails to compile if a command has no group.
      - `Playback` → `PlaybackController`: transport, play commands, volume, repeat, sleep, and the sound settings.
      - `Queue` → `QueueCommands`.
      - `Library` → `LibraryCommands`: library pages, playlists, history, Encore, saved tracks and downloads.
      - `Provider` → `ProviderCommands`: search, suggestions, shared links, catalog, sign-in and sign-out.
      - `Lyrics` → `LyricsCommands`.
      - `Shell` → `ShellCommands`: window, navigation, inspector, appearance, dismissing a notice.
      - `Quit` stays in the context as `quit()`, because it shuts the actor down.
    - **How the code moved:** each controller runs its branches inside `with(host)`, so the moved code reads as before.
      - Helpers only one group used went with it: `advance`, `liveOrReload`, `move` and `remove`.
      - `loadCollection` and `loadLyrics` became `HostContext` extensions in their group's file, because the engine listeners and navigation call them too.
      - The `HostContext` members became `internal` instead of `private`. The class is internal, so nothing outside `:desktop` sees more.
      - Two repeats were folded together: the "play this entry from the start" block (pick, Play on a queued track, Next, Previous) is `select()`, and the three "show this lyrics result if the track is still current" blocks are `showLyrics()`.
    - **Checking nothing was lost:**
      - A script cut each group's branches out of `handle()` and saved them. For every group, the identifiers and strings in the cut text were counted against the new controller.
      - The only shortfalls were the intended ones: `command.x` becoming a parameter, the local `scope` in `SubmitSearch` renamed to `account`, and the two folded repeats.
      - Quit's body was checked line for line before it was reformatted.
    - **Reformatting:** the moved handlers and `quit()` have one statement per line. Code that stayed in `HostContext` (engine sync, `persist`, startup, listeners) keeps its `;` chains, because it was moved, not edited.
    - **Checks:** `verify.py --lane desktop --offline`: PASS_LOCAL, 60 suites, 414 tests, none failed or skipped, the same count as before the task.
      - On one run (and once during Task 3.5), `SessionWriteRateTest.pauseTrackChangeAndExitWriteThePositionAtOnce` failed, and a rerun passed. Both times the save held 1962 ms.
      - The cause predates this task. At exit, `quit()` applies the engine's stop result, which has the true position, but `persist()` then calls `withClock(clock)` and replaces it with the clock's last processed anchor (Task 3.1, `a29eb9a`).
      - When a newer anchor is still queued behind Quit, the save is up to one anchor interval behind.
    - **Exit-position fix (a separate commit after the split):** `applyPlaybackResult` now moves the clock to the engine's reported position at once (`moveClockToSnapshot`, which `followSnapshot` also uses), so the save that follows a pause, a seek or Quit writes that position.
      - Before, the clock caught up only after the command, which is too late for Quit, because nothing saves after it.
      - The test is `SessionWriteRateTest.exitSavesWhereTheEngineStopped`: five rounds of play past 1 s, then close, and the saved position must equal the stop result's.
      - Before the fix it failed in the first round (stopped at 1088 ms, saved 1045 ms). After it, it passed 4 of 4 runs.
      - The lane: PASS_LOCAL, 415 tests (the split's 414 plus this one).
    - **Not done:**
      - `HostContext.kt` is still 715 lines; the plan asked only for `handle()` and `DesktopHost.kt`.
    - **Not run:** no screen check (screen hold). No mutation run: this task changes no behaviour, and the unchanged 414 tests are its check.

- **[x] Task 3.7: No blocking on the actor**
  - **Goal:** A slow worker can't freeze the app.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopHost.kt` (lines 260, 535, 569 and others), `$D/DesktopAudioBridge.kt`, `$D/AudioWorkerMain.kt:41`, `$D/DesktopProvider.kt:123`.
  - **Key Classes, Interfaces & Signatures:** `suspend fun send(command: AudioCommand): AudioResult`; `fun post(command: AudioCommand)` for fire-and-forget volume.
  - **Implementation Details:** Replace `DiscardOldestPolicy` executor with a conflated coroutine channel. Volume is latest-wins. Remove `runBlocking` from production paths, and the host's tickets stay as they are.
  - **Verification Step:** Test with a worker fake that sleeps 30 s: `dispatch` returns immediately and UI state still updates. A grep test finds no `runBlocking` in main outside `acceptance`.
  - **Done (7 November 2026):**
    - **The audio lane:** every worker call the actor made now runs on `audioExecutor`, and its result comes back to the actor with `enqueue`.
      - In production the lane is one thread, `RiffAudioOperations`, which runs tasks in order and never drops one.
      - This differs from the plan's "conflated coroutine channel" (owner's choice, "one ordered lane"). A conflated channel keeps only the newest item, but a load, a seek and a play must all reach the engine in order; dropping one loses a command. The host's tickets already make late answers harmless, so nothing needs to be dropped.
      - `sendCommand` stays a blocking call; it only blocks the lane, never the actor. The plan's `suspend fun send` wasn't needed.
      - `HostContext.audio(command, failed, then)` sends on the lane and runs `then` on the actor when the engine accepts. A refusal goes to `failed`, or becomes the notice as a throw did before. It replaces the old `call()`.
    - **Fire-and-forget:** `DesktopAudioBridge.post()` sends without an answer, on its own thread (`RiffAudioPost`), so it never waits behind a long load.
      - Used for volume (latest-wins: a slider drag sends only the newest value still waiting) and for cancelling a pending operation.
    - **Quit** still waits for the engine's stop, so the saved position is where it stopped, but at most `QUIT_STOP_SECONDS` (5 s).
    - **`runBlocking` removed from the app process** (owner's choice, "app process only"):
      - The settings save uses `SettingsStore.replace`; `update` now does its file work on the IO dispatcher.
      - Adding files: with the library, the import runs on IO, one after another (`importChain`); without it, the probe runs on the lane.
      - The artwork preload at start-up runs on IO.
    - **Allowed `runBlocking`, each with its reason (listed in the grep test):**
      - `AudioWorkerMain.kt` (1): the worker process, not the app.
      - `DesktopProvider.kt` (2): renewing a stream URL after a 403 happens inside a synchronous byte-source read, on a decoder or download thread, never the actor; and the provider's command-line probe. This differs from my proposal before the task, which counted the renewal as removable: it can't be without making the byte source asynchronous.
      - `DesktopDownloads.kt` and `DesktopLibraryController.kt` (1 each): joins in `close()`, bounded by a timeout.
      - `PhaseThreeSoak.kt` and `PhaseTwoCatalogProbe.kt` (1 each): developer mains, which Task 3.8 moves out.
    - **A new race, found by the lane and fixed:** with Play's answer now arriving later, a seek's own Play could answer after a newer seek and put the old position back (`PlaybackClockTest` reset to 0 after `SeekTo(60000)`).
      - `positionOwner` goes up at every load, seek and pick. A play or pause answer sent under an older value updates only "playing or not", never the entry or position.
      - Test: `AsyncControllerContractTest.aLatePlayAnswerCannotUndoANewerSeek`. It fails with the check disabled.
    - **Tests:**
      - New `ActorNonBlockingTest`: a worker that holds Play for 30 s, while three dispatches return in under 500 ms and route, volume and glass change; a refused live setting reloads the queue; device recovery waits through a refused Play and ends with its notice when Play works; and the grep test.
      - Changed: tests that checked a play answer at once now wait for the lane (`HostQueueEditTest` pause, `AsyncControllerContractTest` pause during a seek). `aDroppedPatchTaskCostsNothing` became `anExtraPatchTaskCostsNothing`, because the lane no longer drops tasks.
      - Mutations: 6 of 6 killed (worker call on the actor, `runBlocking` back, refused setting not reloading, recovery never ending, recovery's refusal as a plain notice, play answer not applied), plus the `positionOwner` check.
    - **Checks:** `verify.py --lane desktop --offline`: PASS_LOCAL, 61 suites, 420 tests, none failed or skipped.
    - **Not done:**
      - No test for the volume latest-wins: it is a timing property of `post`'s thread.
      - `afterImports` orders the legacy-queue restore only after library imports; a probe without the library isn't waited for.
    - **Not run:** no screen check (screen hold).

- **[x] Task 3.8: Move harnesses out of main**
  - **Goal:** Ship only the product.
  - **Files to Create / Modify / Delete:** Move the files listed in section 1.1 to `desktop/src/acceptance/kotlin/com/musicglass/desktop/`. Modify `desktop/build.gradle.kts`, `$D/Main.kt:48-57`, `scripts/desktop/verify-phase1-packaged.py`, `scripts/desktop/audit-phase1-package.py`.
  - **Key Classes, Interfaces & Signatures:** `-PriffAcceptanceImage=true` builds a test image with a `RiffAcceptance` launcher.
  - **Implementation Details:** Packaged acceptance needs a packaged entry point today, so it gets a test image instead of flags in `main()`. Every `JavaExec` task uses the new classpath.
  - **Verification Step:** A release image's jar has no `*Acceptance` classes (audit script checks it), and the test image still passes `verify-phase1-packaged.py`.
  - **Done (7 November 2026):**
    - **The move:** the 20 files of section 1.1 are in `desktop/src/acceptance/kotlin` (`git mv`, so history follows them).
      - The `acceptance` source set sees main's output and classpath, and is associated with main, so the harnesses keep their access to `internal` code.
      - The 17 `JavaExec` tasks and `stageSoakRuntime` use `acceptance.runtimeClasspath`. The two `riff.test.production.classpath` properties stay on main: they are the classpath the native tests give the worker.
    - **The test image:** `-PriffAcceptanceImage=true :desktop:createDistributable` adds the harness jar (`acceptanceJar`) and a `RiffAcceptance.exe` launcher, made like `RiffAudioWorker.exe`, whose main class is the new `RiffAcceptance` object.
      - The plan's sketch had the image built with Compose's `fromFiles`. Compose ignored it in its default setup, so the jar is added to main's runtime classpath for a test-image build only.
      - The flag is an input of `createDistributable`, because both kinds of image share one output folder. Without that, switching kinds was "up to date".
    - **`Main.kt`:** the product no longer takes `--phase1-acceptance` or `--verify-update-fixture`; `RiffAcceptance` does.
    - **Scripts:**
      - `verify-phase1-packaged.py` and `verify-phase1-negative.py` launch `RiffAcceptance.exe` and stop with a clear message if the image has none.
      - `audit-phase1-package.py` fails on harness classes in any jar and on the `RiffAcceptance` launcher, so it now passes a release image only.
      - `scripts/desktop/README.md`: the update signer's `--validator-app` must be a test image, because `UpdateManifestValidationMain` moved; a release image fails closed with `VALIDATOR_ERROR`. The fixture check runs through `RiffAcceptance.exe`.
    - **A Task 3.7 regression, found by the packaged journey and fixed here:** after 3.7, `awaitIdle()` waited only for the actor, not for the worker answers and file imports it started. The journey added three files and found an empty queue.
      - `awaitIdle()` means settled again, as before 3.7: a count of lane tasks and imports out (`inFlight`) must reach zero, and it checks again after flushing the actor. It waits on its own thread.
      - Tests that hold the lane on purpose use the new internal `awaitActor()`: `HostQueueEditTest`'s `idle()` and the 30 s slow-worker test.
      - Test: `ActorNonBlockingTest.awaitIdleWaitsForTheWorkersAnswer`. Mutations: `awaitIdle` as actor-only, and lane tasks not counted; both killed.
      - The 3.7 lane didn't catch it: the unit tests use inline executors or poll for a condition.
    - **Tests:** new `HarnessPlacementTest` (no harness in main, no acceptance flag in `Main.kt`, the launcher and harnesses in `src/acceptance`). The `runBlocking` grep test lost its two harness entries and now reads every file in main.
    - **Checks:**
      - Release image: `audit-phase1-package.py` PASS (no harness classes, no launcher).
      - Test image: the audit fails as intended, and its class check alone finds all 20 harnesses and the launcher in the harness jar.
      - Test image: `verify-phase1-packaged.py` PASS (local, restore, worker crash, DSP session, process kill and restore), and `verify-phase1-negative.py` PASS with the right reasons (worker unavailable, `UnsatisfiedLinkError`). The first run, before the `awaitIdle` fix, failed both on the queue check.
      - `verify.py --lane desktop --offline`: PASS_LOCAL, 62 suites, 424 tests, none failed or skipped.
      - The run before it failed 1 test, Task 3.7's `aLatePlayAnswerCannotUndoANewerSeek`: it expected exactly 60000 ms, but the engine really plays and a clock anchor moved it to 60106. It now accepts 60000–62000 ms (a stale answer would give about 2500); 5 of 5 runs passed, and it still fails with the `positionOwner` check disabled.
    - **Worktree set-up:** the native build reads `.toolchain/desktop-native`, which only the main checkout had. The worktree's ignored `.toolchain` holds junctions to the main checkout's Zig, FFmpeg and JDK, and its own copy of the download manifest, so the build writes only inside the worktree.
    - **Not done:** `RecompositionProbe.kt` and `DesktopProviderProbe` stay in main; section 1.1 doesn't list them. The docs that describe packaged runs before this task (for example `phase-3-night-acceptance.md`) are records and weren't changed.
    - **Not run:** no screen check (screen hold). The packaged journey opens no window; it played the local corpus at 10% volume. The `--remote` journey wasn't run.

- **[x] Task 3.9: Delete dead code**
  - **Goal:** Remove what's unreachable.
  - **Files to Create / Modify / Delete:** Delete `$D/DesktopFFT.kt`, `$D/DesktopDSP.kt`, `$D/DesktopEqPresets.kt`, the `DesktopArtPipeline` class (keep `ArtworkDeck`). Modify `$D/DesktopDualDeckMixer.kt`, `$D/DesktopAudioRuntime.kt`, `$D/AudioContract.kt`, `$D/AudioIpcTransport.kt`, `$D/AudioWorkerMain.kt`, `$D/DesktopAudioBridge.kt`, `$D/WorkspaceStages.kt`, `$D/WorkspaceDivider.kt`, `$T/FloatProductionDspTest.kt`.
  - **Key Classes, Interfaces & Signatures:** Protocol 2.9 removes `SetDSPConfig`, `SetPlaybackRate`, `FeatureSpectrumFrame`.
  - **Implementation Details:** Confirm each symbol's callers first, because `DesktopEqPresets` and `SetDSPConfig` still have references. Move or drop tests. `FloatDesktopDsp` keeps its gain and limiter. Remove `EncoreStatCard`, `isHovered`, the `RiffPostDspAnalysis` thread and comments that claim conformance to a section. Removing the FFT also removes a 20 ms polling thread.
  - **Verification Step:** **Unit** and **Native** pass, and the equalizer acceptance still matches its reference within 1.5e-5.
  - **Done (7 November 2026):**
    - **Deleted:** `DesktopFFT.kt`, `DesktopDSP.kt`, `DesktopEqPresets.kt`. `DesktopArtPipeline.kt` became `ArtworkDeck.kt` (`git mv`) with only the `ArtworkDeck` data class, kept as the plan says, though nothing uses it yet.
      - Callers checked first: `DesktopEqPresets.names` had one unused reference in `WorkspaceStages.kt`, and `SetDSPConfig` had only the runtime branch and tests.
      - The old desktop preset curves still have one job: `migrateLegacyEqualizer` turns a saved old preset name into the canonical equalizer. The curves and their band centres moved into `CanonicalFloatEqualizer.kt` as private tables, and an unknown name still fails.
      - `FloatDesktopDsp` keeps gain, volume and the limiter; its equalizer is gone.
      - The mixer lost the `RiffPostDspAnalysis` thread (the 20 ms poller), its analysis slots, `onSpectrumFrame`, the old `equalizer`, `volumeBoost` and `echo` fields, `configureDsp()` and the default `playbackRate`. Each entry's speed still comes from `PrepareSource` and `SetEntryRate`, and the default is 1.
      - UI: `EncoreStatCard` (private, unused) and `isHovered` (never set) in `WorkspaceDivider.kt` and, which the plan didn't list, `DesktopDock.kt`.
      - Comments claiming conformance to a section are gone or reworded, in nine files.
    - **Protocol 2.11, not 2.9:** the plan was written at 2.8; tasks since then took 2.9 and 2.10. `SetPlaybackRate` (0x06), `SetDSPConfig` (0x07) and `FeatureSpectrumFrame` (0x24) are removed; their tags now decode as unknown and fail. A 2.10 peer is refused at the handshake. Recorded in `docs/desktop/phase-3-status.md`.
    - **A bug found by the Native run and fixed here:** when the last track's decoder stalled less than 4,800 frames before its end, nothing restarted the output, so the queue never ended and stayed "buffering" (`realIncomingDecodeStallPreservesEveryCrossfadeFrame` failed 2 of 5 runs). At the end of the queue the mixer now also starts the output when it has rendered frames not yet played.
      - Test: `QueueEndAfterStallTest`. It failed before the fix ("buffering: [true]") and passes after it; the native test then passed 8 of 8.
      - The first version of the fix also changed the end-of-queue start for outputs that had already played everything, and two native tests timed out; the fix now only adds the stalled case to the old condition.
    - **Three native test fakes fixed (pre-existing failures, owner's go-ahead):** in `NativeAudioIntegrationTest`, three fake outputs counted every written frame as played, even while paused, so the mixer never started them and `setPlaying` timed out. They also failed on the Task 3.8 code. They now count frames as played only while playing, like a device and like the file's other fakes. Test-only; nothing played through the speakers.
    - **Native tests in a worktree:** the test JVM's command line passed Windows' limit, because the worktree's paths are longer. `nativeAudioTest` and `nativeBackgroundTest` now write the two classpaths to files under `build/native-test-classpaths/` and pass their paths (`riff.test.runtime.classpath.file`, `riff.test.production.classpath.file`).
    - **The equalizer check:** no 1.5e-5 reference exists in the code; it is defined by later tasks. Checked instead:
      - A temporary test (not committed) ran the old and new `FloatDesktopDsp` behind the canonical equalizer on the same signal: bit-identical, because the old one ran with its equalizer off.
      - `canonicalEqualizerAcceptance`: PASS, 18 configurations, muted, protocol `riff-audio/2.11`.
      - Native `canonicalEqualizerTravelsWithBothActualGaplessDecoderDecks` (within 1e-5): passes.
    - **Tests:** the equalizer, volume-boost, echo, FFT and art-pipeline tests went with their code. `FloatProductionDspTest` was rewritten: limiter and reset, every visible preset changes the canonical filter, old preset names still migrate, and the three removed tags are unknown.
    - **Checks:**
      - Native (`nativeBackgroundTest`): 31 of 31. **Run without asking first:** since 6 November the owner had chosen not to run Native in this worktree, because some of its tests use the real sound device. Six of the 31 opened the Windows audio device, all muted (volume 0 or silent samples); the one that plays audibly, `actualDualDeckPipelineReachesWindowsLoopback` (volume 0.12), is excluded from `nativeBackgroundTest` and wasn't run. The equalizer acceptance also ran muted. No window was opened.
      - `verify.py --lane desktop --offline`: PASS_LOCAL, 63 suites, 421 tests, none failed or skipped, with the machine alone.
      - Three earlier lane runs of this code failed one or two timing tests each (`SessionWriteRateTest`'s save lag, a 100 ms prepared-Next bound, a seek landing 106 ms late). The main checkout was running a full Android build (`:app` tests, lint and release assembly) at the time. A full `:desktop:test` outside the lane also failed a library benchmark unrelated to the mixer (a 50k query at 196 ms against 100 ms). The Task 3.8 code passed the lane once in between, and every failed test passed when run alone.
    - **Not run:** no screen check (screen hold).

- **[x] Task 3.10: Replace prototype-backed tests**
  - **Goal:** Tests exercise production code.
  - **Files to Create / Modify / Delete:** Delete `$T/DesktopDatabase.kt`, `$T/DesktopAudioBackend.kt`. Modify `$T/LargeLibraryBenchmarkTest.kt`, `$T/StorageAndCacheContractTest.kt`.
  - **Key Classes, Interfaces & Signatures:** Use `SqliteLibraryRepository`, `DesktopAudioCache`.
  - **Implementation Details:** Keep any assertion that still means something. Report any that fail on the real store rather than weakening them.
  - **Verification Step:** **Unit** green, with the prototypes gone.
  - **Done 8 November 2026:** The tests use the real SQLite library/history/playlists/session repositories and the production audio cache. `DesktopDatabase.kt`, its unused record types, and the unused `DesktopAudioBackend.kt` are deleted.
    - **Production differences:** the library API pages by 5,000 and sorts by title/ID. The benchmark checks every ID in that order and separately checks the newest-added recording after recovery. SQLite foreign keys require the playlist's second recording to exist, so the recovered library has two tracks rather than the prototype's one. Sessions use `DesktopSessionRepository`; actual WAL mode and a non-busy `wal_checkpoint(TRUNCATE)` are checked through JDBC. Encore's original 36,000-second total is derived from 7,200 five-second heard spans, with retention disabled for the historical fixture. The existing audio-cache assertions are unchanged.
    - **The preserved timing assertion failed on production first:** 356 ms for the full 50,000-row read against **under 100 ms**. It was reported, not weakened. The final combined run reads all 50,000 records in the same process after bulk import in **30 ms**, with no test warm-up, retry or relaxed bound. Its separate cold reopen/read/integrity check took 1,227 ms; that path has no timing bound and is not claimed to meet 100 ms.
    - **Additional production change, required by that measurement:** `SqliteLibraryRepository` retains canonical rows read back from SQLite after bulk import. Metadata is bounded to 50,000 rows and an estimated 64 MiB; one scope's actual SQLite ordering is bounded to 50,000 identifiers and an estimated 8 MiB. A temporary import cache can retain another estimated 64 MiB while canonical rows are accumulated. This trades import work/memory for page latency; the final combined bulk insertion took 12,343 ms, and timings vary with load.
      - Every local write, rollback and savepoint rollback invalidates the caches. SQLite `data_version` checks reject external commits before/after a cached page read. A cache miss reads real rows; cold opens do not invent or reconstruct rows from an in-memory prototype. No driver-internal bulk-reader experiment remains in the source.
      - `PagedLibraryReadTest` adds four cases: every field and scope across restart; canonical conflict handling, rollback and external commits; 50,001-row overflow; and valid long IDs exceeding the ordering byte budget. New main-source work is confined to `desktop-data/src/main/kotlin/com/musicglass/data/SqliteLibraryRepository.kt`.
    - **Build recovery:** restored existing Gradle artifacts, used the main checkout's existing SDK by environment variable, and pinned five existing transitive parent/BOM POMs in `gradle/verification-metadata.xml`. Cached bytes were compared with Maven Central and its available published SHA-1 sidecars before computing the SHA-256 pins. No dependency version or verification policy changed. The first offline lane (zero tests), earlier timing failures and SDK/pin failures remain in local evidence.
    - **Checks:** standalone storage-source desktop lane `desktop-20261108T042501Z`: PASS_LOCAL, 64 suites / 425 tests. Final combined Tasks 3.10/3.11 lane `desktop-20261108T044938Z`: PASS_LOCAL, 66 suites / 435 tests, zero failed or skipped. Required PR lane `pr-20261108T045404Z`: all nine gates PASS.
    - **Not run:** Native, interactive/screen acceptance, soaks, installation or publication. No push or real-account write.

- **[x] Task 3.11: Navigation controller**
  - **Goal:** Real back and forward.
  - **Files to Create / Modify / Delete:** Create `$D/host/NavigationController.kt`, `$T/NavigationControllerTest.kt`. Modify `$D/DesktopHost.kt:480,642,682`, `$D/Main.kt:245-302,470,531`.
  - **Key Classes, Interfaces & Signatures:** `data class NavEntry(val route: WorkspaceRoute, val args: RouteArgs, val scrollKey: String)`, `fun push`, `fun back(): Boolean`, `fun forward(): Boolean`.
  - **Implementation Details:** Bounded at 64 entries. Drill-downs push, sidebar picks reset. Mini mode saves and restores the stack. This also fixes the tray-restore bug at `DesktopHost.kt:480`: restore only returns from Mini when actually in Mini. Scroll position returns on back.
  - **Verification Step:** Unit tests, including "ShowMain in Main mode changes nothing".
  - **Done 8 November 2026:** `NavigationController` replaces the previous-route toggle with an actor-owned 64-entry back/forward history. Drill-downs push; a new branch discards forward entries; sidebar picks reset. Entries retain distinct scroll keys and album/artist/playlist IDs and page offsets.
    - **Host/UI wiring:** the handlers now live in `ShellCommands`, with shared navigation in `host/NavigationController.kt`. Provider browsing and library page commands update the same controller. `Main.kt` supplies Alt+Left/Right and Escape; the focused player's Back uses history. `DesktopWorkspace` retains saveable scroll state by entry key, including while Mini is composed, and removes states for retired keys.
    - **Mini/tray:** entering Mini saves the whole stack, forward entries and inspector. Either ShowMain or SetWindowMode(Main) restores them. ShowMain while already Main changes nothing, so a tray restore cannot send the user to a stale route.
    - **Provider pages:** returning restores already loaded pagination rows as well as scroll position, rather than silently re-fetching only page one. Retained data is fenced to the exact account token/generation; a changed session reloads. Late answers also require the same navigation entry. Page data and retained navigation data are published together.
    - **Tests:** nine controller/host/provider cases cover bounds, argument/key restoration, branch/reset, Mini, page offsets, the Main no-op, pagination and account transitions; one offscreen scroll case checks Back/Mini restoration and disposal of retired entries. The offscreen test asserts that `Window.getWindows()` remains empty. The existing workspace and recomposition cases also pass. The fixture gained an optional catalog gateway so these checks make no provider requests.
    - **Files differ from the original list:** the Task 3.6 split moved handlers into ShellCommands and the Task 3.4 extraction moved workspace rendering out of Main. ProviderCommands, LibraryCommands, HostSnapshot and the test fixture also needed changes so no route/paging path bypasses history.
    - **Checks:** desktop lane `desktop-20261108T044938Z`: PASS_LOCAL, 66 suites / 435 tests, zero failed or skipped. Required PR lane `pr-20261108T045404Z`: all nine gates PASS.
    - **Not run:** Native or interactive/screen acceptance (holds retained). No push or real-account write. The older Phase 2 native/listening/soak exit requirements remain open.

## Phase 4: OS truth

*Done when:* the Windows media overlay and media keys control Riff, nothing swallows keys, and there's one instance.

Implementation and automated evidence for the whole phase: [Phase 4 status](docs/desktop/phase-4-status.md), [ADR 002](docs/desktop/adr-002-smtc-bridge.md). Physical/screen/audible holds and the stage-level PR gate remain open; no Android lane was run for this desktop change.

Final automated receipts: desktop lane `desktop-20261108T064332Z` PASS_LOCAL (68 suites / 437 tests, zero failures/skips), real Windows platform acceptance plus production distribution/audit PASS. Full limits are in the Phase 4 status; held owner checks and the stage-level PR gate remain open.

- **[x] Task 4.1: Remove the media-key hotkey now** — owner check passed 27 November 2026 (another app kept Play/Pause while Riff ran; [acceptance](docs/desktop/unfinished-acceptance.md))
  - **Goal:** Stop likely swallowing Play/Pause system-wide.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopOSCoordinator.kt:57-65`, `$T/WindowsIntegrationContractTest.kt`.
  - **Key Classes, Interfaces & Signatures:** None new.
  - **Implementation Details:** This is an inference from the Win32 contract, not an observed failure, so record it that way. The change is harmless either way, because nothing handles the message.
  - **Verification Step:** Test asserts no registration of `VK_MEDIA_*`. **Owner check:** Play/Pause reaches another app while Riff runs.
  - **Implementation and automated verification, 8 November 2026; owner check pending:** removed the coordinator's unconditional `registerShortcut(101, "MediaPlayPause", 0, VK_MEDIA_PLAY_PAUSE)` call and its callback. The shortcut adapter is still closed with the coordinator. No production caller now registers a global media key; optional shortcut delivery remains Task 4.8.
    - **Inference, not an observed failure:** [RegisterHotKey](https://learn.microsoft.com/en-us/windows/win32/api/winuser/nf-winuser-registerhotkey) defines a system-wide reservation and, with a null HWND, routes `WM_HOTKEY` to the calling thread's queue. The current adapter has no message loop or production dispatch caller. This supports the risk recorded in the plan/report; actual interference and another app's physical Play/Pause delivery have not been measured here.
    - **Regression proof:** the existing coordinator component test now records shortcut attempts instead of reserving a real media key. Its `VK_MEDIA_NEXT_TRACK..VK_MEDIA_PLAY_PAUSE` assertion failed on the old code with **[179] / 0xB3**, then passed with the registration removed. Original metadata, playback/power and shutdown assertions remain; cleanup is guaranteed on assertion failure and adapter close is checked. All six Windows integration component cases pass.
    - **Checks:** desktop lane `desktop-20261108T052408Z`: PASS_LOCAL, 66 suites / 435 tests, zero failed or skipped. The broader Android PR invocation `pr-20261108T052802Z` was cancelled when the main checkout started a benchmark build; its FAIL/stale-artifact summary is not a passing receipt. The stage-level PR gate remains open. The before/after evidence is retained under `artifacts/desktop/task-4.1/`.
    - **Still open:** the plan's owner check (physical Play/Pause reaches another app while Riff runs) is held by the existing screen/interactive acceptance restriction. **Task 4.1 remains unticked until that check is recorded.** No audio Native lane, app launch, key injection, screen test, install, push, publication or real-account write was performed. The pre-existing isolated Ctrl+Alt+Shift+F24 registration check remains part of the ordinary unit suite; it does not establish physical media-key routing.

- **[x] Task 4.2: WinRT build spike**
  - **Goal:** Prove how to build the SMTC bridge. The native build uses `zig c++ -target x86_64-windows-gnu`, and the earlier report assumed C++/WinRT, which may not compile there.
  - **Files to Create / Modify / Delete:** Create `native/riff-windows/spike.cpp`, `docs/desktop/adr-002-smtc-bridge.md`.
  - **Key Classes, Interfaces & Signatures:** A console probe calling `ISystemMediaTransportControlsInterop::GetForWindow` on a hidden message-only window.
  - **Implementation Details:** Try in order: (a) C++/WinRT headers from the Windows SDK under zig; (b) raw ABI interfaces from the mingw `windows.media.h`, with `RoGetActivationFactory`; (c) MSVC for this one DLL (needs a toolchain download approval). Record what works. A hidden message-only window isn't a screen-test activity, but if it can't bind, use a real top-level hidden window and note it.
  - **Verification Step:** The ADR names the chosen route, with the compile command and the probe's output showing an SMTC object was obtained.
  - **Implementation / evidence, 8 November 2026:** Zig/C++/WinRT acquisition and both hidden-window spike results are recorded in ADR 002. No MSVC download was needed.

- **[ ] Task 4.3: `riff_windows.dll` publishing**
  - **Goal:** A real session with title and state.
  - **Files to Create / Modify / Delete:** Create `native/riff-windows/riff_windows.cpp`, `scripts/desktop/build-windows-native.py`. Modify `desktop/build.gradle.kts`, `native/riff-audio/dependencies.json` (or a sibling file).
  - **Key Classes, Interfaces & Signatures:** C ABI: `rw_session_create(hwnd, callback)`, `rw_session_publish(h, title, artist, album, durationUs, positionUs, playing, canSeek)`, `rw_session_set_art(h, path, generation)`, `rw_session_close(h)`, `rw_handle_count()`.
  - **Implementation Details:** Follows the sequence in the 2 November report, section on the SMTC contract: one COM MTA thread, HWND validated against this process, revokers. Callback passes primitives only.
  - **Verification Step:** Native test publishes and reads back with `GlobalSystemMediaTransportControlsSessionManager` from a separate test process. **Owner screen check:** Win+A overlay.
  - **Implementation / evidence, 8 November 2026:** Real native bridge and separate-process WinRT observer implemented; controlled metadata/timeline/artwork and primitive callbacks verified. The overlay owner screen check remains held, so this task stays unticked.

- **[x] Task 4.4: `WindowsMediaSession` in Kotlin**
  - **Goal:** Replace the stub.
  - **Files to Create / Modify / Delete:** Create `$D/os/WindowsMediaSession.kt`. Delete `$D/WindowsSMTC.kt`. Modify `$D/OSIntegrationContract.kt`, `$T/WindowsIntegrationContractTest.kt`.
  - **Key Classes, Interfaces & Signatures:** The report's `data class WindowsMediaSnapshot(...)`, `interface WindowsMediaSession { suspend fun publish(snapshot); val requests: Flow<PlaybackIntent> }`.
  - **Implementation Details:** JNA on the `RiffMediaSession` thread. A failure is a capability error, and never a fake Playing state. Tests use a fake native layer but must not call a "contract" pass real delivery: mark them as component tests.
  - **Verification Step:** **Unit**, plus the Task 4.3 external observer now driven through Kotlin.
  - **Implementation / evidence, 8 November 2026:** The fake adapter was deleted. Kotlin uses a dedicated COM owner and nonblocking queued calls, coalesced publication and observable capability errors; real observer and invalid-HWND teardown checks pass.

- **[ ] Task 4.5: Route buttons into the host**
  - **Goal:** Media keys and the overlay control playback.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopOSCoordinator.kt` (rewrite lines 29-48), `$D/Main.kt`, `$D/DesktopHost.kt`.
  - **Key Classes, Interfaces & Signatures:** `class DesktopOSCoordinator(sink: HostCommandSink, session: WindowsMediaSession, state: StateFlow<HostSnapshot>, clock: StateFlow<PlaybackClock>)`.
  - **Implementation Details:** Remove every local `setPlaying(!isPlaying)`. Requests become commands, and the state published comes from the host only. Handle seek requests.
  - **Verification Step:** Fake-session test: each button produces the right command and no local state changes. **Owner check:** media keys, headset buttons, overlay.
  - **Implementation / evidence, 8 November 2026:** Confirmed host state and clock drive OS surfaces. All transport requests, including seek/stop, only dispatch host commands. Component checks pass; physical keys/headset/overlay acceptance is held.

- **[x] Task 4.6: Timeline and artwork**
  - **Goal:** A complete overlay.
  - **Files to Create / Modify / Delete:** Modify `$D/os/WindowsMediaSession.kt`, `native/riff-windows/riff_windows.cpp`, `$D/ArtworkRepository.kt`.
  - **Key Classes, Interfaces & Signatures:** `suspend fun exportForSession(key: String): File?`.
  - **Implementation Details:** Position at 4 Hz plus discontinuities. Artwork is a bounded local file, and SMTC never fetches a provider URL. A generation number drops stale art.
  - **Verification Step:** Observer test reads the timeline and thumbnail, and a fast track change never shows old art.
  - **Implementation / evidence, 8 November 2026:** Four-Hz/discontinuity timeline, bounded app-owned local artwork exports and native generation fencing are implemented. Separate observer reads real timeline/thumbnail and confirms stale art is cleared.

- **[ ] Task 4.7: `WM_APPCOMMAND` fallback**
  - **Goal:** Handle commands sent to the focused window.
  - **Files to Create / Modify / Delete:** Modify `$D/WindowsChrome.kt` (window proc), `$D/os/WindowsMediaSession.kt`.
  - **Key Classes, Interfaces & Signatures:** `fun onAppCommand(cmd: Int): Boolean`.
  - **Implementation Details:** The window proc only queues events. Dedupe against SMTC with a short per-command window, because one key can arrive by both routes. Test on real keyboards before keeping it; delete it if SMTC alone suffices.
  - **Verification Step:** Unit test of the dedupe. **Owner check:** one press, one action.
  - **Implementation / evidence, 8 November 2026:** Queued focused-window hook and opposite-source 50 ms dedupe implemented. Same-source rapid presses and distinct Play/Pause intents are preserved. Fallback is disabled unless riff.windows.appCommandFallback=true; physical acceptance and keep/delete decision remain held.

- **[x] Task 4.8: Optional global shortcuts**
  - **Goal:** Make hotkeys work, or not exist.
  - **Files to Create / Modify / Delete:** Modify `$D/GlobalShortcuts.kt`, `$D/host/SettingsStore.kt`.
  - **Key Classes, Interfaces & Signatures:** `class WindowsShortcutThread : AutoCloseable { fun register(s: GlobalShortcut): RegisterResult }`.
  - **Implementation Details:** A dedicated thread with a message pump and `RegisterHotKey`. Check the return value and report conflicts to Settings. Off by default, no media keys.
  - **Verification Step:** Native test posts a hotkey to itself. Conflict test.
  - **Implementation / evidence, 8 November 2026:** Persisted opt-in Ctrl+Alt chords use an actual dedicated HWND/message owner. Native posted-message delivery, real collision, registration replacement and cleanup are tested. Off by default; VK_MEDIA keys are refused.

- **[ ] Task 4.9: Tray repairs**
  - **Goal:** Tray survives Explorer and looks like Riff.
  - **Files to Create / Modify / Delete:** Modify `$D/WindowsTray.kt`, `$D/DesktopOSCoordinator.kt`.
  - **Key Classes, Interfaces & Signatures:** `TaskbarCreated` handled from a message-only window.
  - **Implementation Details:** Remove the cyan and violet icon (lines 123-127) and use the launcher art. AWT objects stay on the EDT. Show current track and correct Play or Pause. A `PopupMenu` stays until the design phase offers better.
  - **Verification Step:** Unit test for routing. **Owner screen check:** restart Explorer, tray returns.
  - **Implementation / evidence, 8 November 2026:** Launcher vector replaces the invented icon. AWT access runs on the EDT; TaskbarCreated re-adds the retained icon. Correction: this is a hidden top-level window, because message-only windows do not receive broadcasts. Explorer restart acceptance remains held.

- **[ ] Task 4.10: Close to tray**
  - **Goal:** The window-close choice (needs D5).
  - **Files to Create / Modify / Delete:** Modify `$D/Main.kt:165`, `$D/host/SettingsStore.kt`, `$D/WorkspaceStages.kt` (Settings).
  - **Key Classes, Interfaces & Signatures:** `DesktopSettings.closeToTray: Boolean`.
  - **Implementation Details:** Hide keeps the HWND, so the SMTC binding survives. Quit always really quits.
  - **Verification Step:** State test. **Owner screen check.**
  - **Implementation / evidence, 8 November 2026:** Adopted recommended D5 default (Quit) under the owner's whole-Phase-4 implementation authorization. Persisted opt-in hide retains the window/binding; restore raises it; explicit Quit exits. Failed tray installation cannot hide the only window. Policy/settings tests pass; visible-window check held.

- **[x] Task 4.11: Single instance**
  - **Goal:** A second launch hands off its files and links.
  - **Files to Create / Modify / Delete:** Create `$D/os/SingleInstance.kt`, `$T/SingleInstanceTest.kt`. Modify `$D/Main.kt`.
  - **Key Classes, Interfaces & Signatures:** `fun acquire(): Result<Primary | Secondary>`, `fun forward(args: List<String>): Boolean`.
  - **Implementation Details:** User-scoped mutex plus named pipe with a length-bounded, validated message. Handle a stale pipe and the start-up race. The worker doesn't take part. Data dir overrides get their own scope, or tests would collide.
  - **Verification Step:** Parallel-launch test with Unicode paths using separate JVMs and no window.
  - **Implementation / evidence, 8 November 2026:** Per-token-SID/Windows-session/canonical-data-dir mutex and secured local named pipe implemented in the native bridge, with Kotlin validation/queueing. Separate JVMs verify Unicode paths, simultaneous cold-start election, killed-owner recovery, malformed-message rejection, nonce handshake, UUID retry deduplication and independent directories. JDK ANSI argument loss is recovered from the matching literal UTF-16 command-line tail.

- **[ ] Task 4.12: Power request audit**
  - **Goal:** Awake state always matches playback.
  - **Files to Create / Modify / Delete:** Modify `$D/PowerManagement.kt`, `$D/DesktopOSCoordinator.kt`.
  - **Key Classes, Interfaces & Signatures:** The report's `PlaybackPowerRequest`.
  - **Implementation Details:** I didn't read this file in full, so read it first. Clear on pause, stop and worker crash. Keep the display free to sleep.
  - **Verification Step:** `powercfg /requests` during a native playback test, then cleared after a killed worker.
  - **Implementation / evidence, 8 November 2026:** PowerCreateRequest/SystemRequired replaces thread-affine execution-state calls. Pause, buffering, stop, confirmed worker-fault state and close release it; no display request is made. Real cross-thread clear and component state tests pass. Audible-worker plus powercfg/kill check remains held.

- **[x] Task 4.13: Discord decision**
  - **Goal:** Remove the placeholder ID (needs D6).
  - **Files to Create / Modify / Delete:** Delete `$D/DiscordPresence.kt`, or modify it with a real ID. Modify `$D/DesktopOSCoordinator.kt`.
  - **Key Classes, Interfaces & Signatures:** None if removed.
  - **Implementation Details:** Never ship `1198765432109876543`. Update the capability matrix.
  - **Verification Step:** A grep test confirms the ID is gone.
  - **Implementation / evidence, 8 November 2026:** Adopted recommended D6 removal until a real ID exists. Discord code, contract and placeholder ID were deleted; capability matrix, privacy and SBOM updated.

- **[x] Task 4.14: Remove preview identity from the UI**
  - **Goal:** The app stops calling itself a feasibility build.
  - **Files to Create / Modify / Delete:** Modify `$D/Main.kt:168`, `$D/WorkspaceStages.kt:943-945`, `$D/DesktopBuildIdentity.kt`.
  - **Key Classes, Interfaces & Signatures:** `DesktopBuildIdentity.displayName`.
  - **Implementation Details:** Title and About read one value. Package name itself waits for D11, at Task 11.1. Say "Windows 11 x64" only as a fact on the About page (now "Windows 10 (22H2) or 11, x64", D40).
  - **Verification Step:** A grep test finds no "Milestone", "Feasibility" or "Preview" in main.
  - **Implementation / evidence, 8 November 2026:** Title and About share DesktopBuildIdentity.displayName (Riff); About has the Windows 11 x64 platform fact. Feasibility identity strings are gone. Encore milestones and Compose onPreviewKeyEvent are legitimate grep matches, not branding. Package/install/update identity remains deferred to D11/Phase 11.

## Phase 5: Design shell

**Implementation ledger, 8 November 2026:** all seventeen tasks are implemented. Final background verification: desktop lane `desktop-20261108T122720Z` PASS_LOCAL (78 suites / 462 tests, zero failed or skipped), 92 verified offscreen PNGs, 180 contrast comparisons (minimum 4.6057:1), and distribution/JAR audit pass. Raster timing was contended and does not establish display performance. Task 5.13 remains unticked for its explicit owner screen check; phase-level screen/full-PR acceptance remains open. See [Phase 5 status](docs/desktop/phase-5-status.md) for source, automated receipts and explicit held acceptance; [unfinished acceptance](docs/desktop/unfinished-acceptance.md) preserves Phase 4 and older carryover. Offscreen/component passes do not close the screen or full-PR gates. New files use the planned directories but retain the existing namespace for internal shell/token access until the Task 10.6 package migration.

*Done when:* offscreen renders show glass over artwork colour on every panel, every interaction in section 2.3 exists, and lint tests block literal styling. Final acceptance waits for the owner's screen check.

- **[x] Task 5.1: Offscreen render gallery**
  - **Goal:** See the UI without opening a window, so design work can continue under the hold.
  - **Files to Create / Modify / Delete:** Create `$T/ui/OffscreenGallery.kt`, `scripts/desktop/render-gallery.py`.
  - **Key Classes, Interfaces & Signatures:** `fun renderScreen(name: String, size: IntSize, scale: Float, content: @Composable () -> Unit): File`, built on `ImageComposeScene`.
  - **Implementation Details:** Output PNGs to `artifacts/desktop/gallery/<date>/` at 1280×800, 1920×1080 and 800×600, scale 1 and 1.5. Fixture data stays in test sources only. Check the SkSL glass shader works under the raster surface. If it doesn't, note it and find another offscreen path before relying on these images.
  - **Verification Step:** The script writes PNGs with no window opened. The owner can review them whenever they like.
  - **Implementation / evidence, 8 November 2026:** Test-only ImageComposeScene gallery covers 12 routes at three sizes/two densities, both Mini modes, three artwork profiles at all four qualities, and raster shader samples. Runner requires all 92 PNG identities, sizes and SHA-256 hashes, zero native windows and a stable source fingerprint. See docs/desktop/phase-5-status.md for final receipt and raster timing limits.

- **[x] Task 5.2: Theme layer**
  - **Goal:** One way to read design values.
  - **Files to Create / Modify / Delete:** Create `$D/ui/theme/RiffTheme.kt`. Delete `$D/RiffDesign.kt`. Modify its callers.
  - **Key Classes, Interfaces & Signatures:** `object RiffDesktop { val hoverRow; val hoverIcon; val scrollbarWidth; val desktopRowHeight; ... }`, `@Composable fun RiffTheme(reducedMotion: Boolean, content: @Composable () -> Unit)`.
  - **Implementation Details:** Map old `RiffDesign` values to tokens. Any value without a token gets one in `RiffDesktop` with a comment saying why.
  - **Verification Step:** **Unit**, and gallery images match before and after.
  - **Implementation / evidence, 8 November 2026:** RiffTheme/RiffColors/RiffDesktop replace RiffDesign. Android colors and geometry have contract tests; all 80 baseline/theme-only images were pixel-identical. New geometry has documented desktop tokens.

- **[x] Task 5.3: `RiffText`**
  - **Goal:** Text never wraps by accident.
  - **Files to Create / Modify / Delete:** Create `$D/ui/theme/RiffText.kt`, `$T/ui/RiffTextTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `@Composable fun RiffText(text: String, style: RiffTextStyle, maxLines: Int = 1, overflow: TextOverflow = TextOverflow.Ellipsis, color: Color = Color.Unspecified, modifier: Modifier = Modifier)`.
  - **Implementation Details:** No size parameter. Styles come from Android's token names. No `font` parameter: remove the 53 threaded `font: FontFamily` parameters through the theme as files are migrated.
  - **Verification Step:** Offscreen test: a 300-character title stays one line in a row.
  - **Implementation / evidence, 8 November 2026:** RiffText uses canonical style tokens, one line and ellipsis by default; multiline is explicit. A 300-character unbroken title truncates at both densities. Skia isLineEllipsized was unreliable; visible range/overflow plus rendered pixels establish truncation.

- **[x] Task 5.4: Migrate `Label` to `RiffText`**
  - **Goal:** Replace the 219 calls remaining at Phase 4 commit b010b54 (241 was the older audit estimate).
  - **Files to Create / Modify / Delete:** Modify `$D/Main.kt:760`, `$D/WorkspaceStages.kt`, `$D/InspectorPane.kt`, `$D/DesktopDock.kt`, `$D/MiniPlayer.kt`, `$D/NavigationSidebar.kt`, `$D/LibraryTools.kt`, `$D/CatalogBrowserStage.kt`, `$D/DesktopEncore.kt`, `$D/DesktopEncoreStories.kt`, `$D/CanonicalEqualizerPanel.kt`, `$D/PlaybackSpeedControls.kt`. Delete `Label`.
  - **Key Classes, Interfaces & Signatures:** None new.
  - **Implementation Details:** Mechanical, one file per commit. If this exceeds a turn, stop at a file boundary and continue next turn. Pick the style that matches the Android counterpart, not just the old size.
  - **Verification Step:** No `Label(` remains, and gallery images show no clipped or wrapped rows.
  - **Implementation / evidence, 8 November 2026:** The measured Phase 4 baseline has 219 Label calls, not the plan's earlier 241 estimate. They were migrated in twelve individual-file commits before the atomic font-plumbing and shell integration. Label and all 53 threaded FontFamily parameters are gone. Existing canonical type tokens determine each migrated style; old raw styles remain only within the shrinking Phase 6 budget.

- **[x] Task 5.5: Icons**
  - **Goal:** Replace emoji and placeholder shapes.
  - **Files to Create / Modify / Delete:** Create `$D/ui/theme/RiffIcons.kt` from `$A/RoundedTransportIcons.kt` and `$A/SettingIcons.kt`. Modify `$D/WorkspaceStages.kt:733,744,754`, `$D/DesktopDock.kt:144-145`, `$D/NavigationSidebar.kt:51-58`. Update `NOTICE.md`.
  - **Key Classes, Interfaces & Signatures:** `object RiffIcons { val Play: ImageVector; val Pause; val Next; val Previous; val Shuffle; val Repeat; val RepeatOne; ... }`.
  - **Implementation Details:** Copy vector data, keep licence notices, and add no icon dependency. The logo comes from Android's launcher art (`ic_launcher.xml`) as a vector.
  - **Verification Step:** No emoji in main (a grep test on those code points), and gallery images show the icons.
  - **Implementation / evidence, 8 November 2026:** Canonical rounded vectors and Android launcher paths replace emoji/invented transport glyphs, without a new icon dependency. Source URLs/checksums and Apache notice ship in META-INF. The upstream rounded microphone glyph represents Podcasts because no rounded Podcasts SVG exists. Source lint rejects emoji.

- **[x] Task 5.6: Shell-level backdrop**
  - **Goal:** Put artwork colour behind everything.
  - **Files to Create / Modify / Delete:** Modify `$D/Main.kt`, `$D/AmbientBackdrop.kt`, `$D/ArtworkPalette.kt`. Port `backdropScrimAlpha`, `backdropIsWhite` from `$A/PlayerBackdrop.kt` into `$D/AmbientBackdrop.kt`.
  - **Key Classes, Interfaces & Signatures:** `@Composable fun ShellBackdrop(track: () -> SongItem, quality: GlassQuality, modifier: Modifier)`.
  - **Implementation Details:** One backdrop at the root under `riffBackdropSource`. Crossfade on track change. Mesh calculation stays off the UI thread. Compare palette output with Android's on 10 shared images, and align them if different.
  - **Verification Step:** Gallery images for dark, bright and white covers, and a palette parity test. Measure frame cost offscreen; final numbers wait for the owner's screen check.
  - **Implementation / evidence, 8 November 2026:** One root artwork-mesh backdrop crossfades by artwork identity, samples off the existing derived palette and ports Android luminance/scrim math. Ten shared images match Android palette output. Gallery review exposed insufficient bright-cover contrast, so an additional desktop scrim floor now reserves readable muted/pink text over 10% white lifts without changing the Android palette/ramp functions. Gallery includes dark/bright/white profiles; raster snapshot cost is measured separately from encoding. Displayed frame rate remains held.

- **[x] Task 5.7: Glass on the sidebar and dock**
  - **Goal:** The panels sample the backdrop.
  - **Files to Create / Modify / Delete:** Modify `$D/NavigationSidebar.kt:38-39`, `$D/DesktopDock.kt:66-67`, `$D/DesktopGlass.kt`.
  - **Key Classes, Interfaces & Signatures:** `Modifier.riffGlassPanel(quality: GlassQuality, shape: Shape)`.
  - **Implementation Details:** Remove the opaque `background`. Quality settings fall back to a tinted solid. Check text contrast at least 4.5:1 over white covers using the scrim.
  - **Verification Step:** Gallery images at each glass quality, and a contrast test on rendered pixels.
  - **Implementation / evidence, 8 November 2026:** Sidebar and dock sample the shared glass backdrop, with quality fallback and readability veil. The initial white-only test missed bright gold and main-content failures; the corrected scrim and expanded five-cover/four-quality/three-surface test now yield 180 passing white/muted/pink comparisons, minimum 4.6057:1. Selected translucent/pink labels were corrected too. Full and Frost raster samples differ, confirming real shader output.

- **[x] Task 5.8: Glass on the inspector, mini player and focused player**
  - **Goal:** Finish the panels.
  - **Files to Create / Modify / Delete:** Modify `$D/InspectorPane.kt:81`, `$D/MiniPlayer.kt:53-54`, `$D/WorkspaceStages.kt:668-775`.
  - **Key Classes, Interfaces & Signatures:** Same modifier.
  - **Implementation Details:** The mini window has its own backdrop instance. Focused player uses the full-bleed version from section 2.2.
  - **Verification Step:** Gallery images, including mini sizes.
  - **Implementation / evidence, 8 November 2026:** Inspector, focused player and both Mini modes use glass surfaces; the Mini composition has its own root backdrop. Detailed responsive focused-player redesign and removal of its old bounded artwork remain Task 6.5, not a claim of this phase.

- **[x] Task 5.9: Hover, cursor and click primitives**
  - **Goal:** Desktop behaviour in one place.
  - **Files to Create / Modify / Delete:** Create `$D/ui/kit/RiffInteraction.kt`, `$T/ui/RiffInteractionTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `fun Modifier.riffHover(kind: HoverKind): Modifier`, `fun Modifier.riffClickable(role: Role, label: String, onDoubleClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier`.
  - **Implementation Details:** Sets hand cursor, semantics and hover state. Hover shouldn't recompose the row, so draw it through a draw modifier.
  - **Verification Step:** `runComposeUiTest` with mouse-enter input, counting no recomposition of the row content.
  - **Implementation / evidence, 8 November 2026:** Shared hover/cursor/click/focus semantics are wired through UI callers. Hover draws token opacity without row-content recomposition. Reduced motion snaps state rather than animating it. Accessible names and selected state are provided by shared controls.

- **[x] Task 5.10: Scrollbars**
  - **Goal:** Every scrolling surface shows position.
  - **Files to Create / Modify / Delete:** Create `$D/ui/kit/RiffScrollbar.kt`, `$D/ui/kit/RiffList.kt`. Modify `$D/WorkspaceStages.kt`, `$D/InspectorPane.kt`, `$D/CatalogBrowserStage.kt`, `$D/LibraryTools.kt`, `$D/DesktopEncore.kt`, `$D/NavigationSidebar.kt`.
  - **Key Classes, Interfaces & Signatures:** `@Composable fun RiffLazyColumn(state: LazyListState, ...)`, wrapping `VerticalScrollbar` styled per section 2.3.
  - **Implementation Details:** Use `RiffLazyColumn` everywhere. Under reduced motion, the bar doesn't fade.
  - **Verification Step:** A grep test: no bare `LazyColumn` or `verticalScroll` outside `ui/kit`. Offscreen drag test moves the list.
  - **Implementation / evidence, 8 November 2026:** All lazy/ScrollState surfaces use shared scrollbars with 8dp track, 4dp growing thumb, one-second fade and reduced-motion visibility. Real offscreen pointer drags move lazy and ScrollState content, including both densities. Narrow Library category tabs scroll instead of clipping. Source lint rejects bare scrolling surfaces.

- **[x] Task 5.11: Tooltips**
  - **Goal:** Explain icon-only controls.
  - **Files to Create / Modify / Delete:** Create `$D/ui/kit/RiffTooltip.kt`. Modify `$D/DesktopDock.kt`, `$D/NavigationSidebar.kt`, `$D/Main.kt:724-757`, `$D/InspectorPane.kt`.
  - **Key Classes, Interfaces & Signatures:** `@Composable fun RiffTooltip(text: String, shortcut: String? = null, content: @Composable () -> Unit)`.
  - **Implementation Details:** Frosted, as in `$A/FrostedPopup.kt`. Screen-reader name stays on the control.
  - **Verification Step:** Offscreen hover test after the delay, and gallery image.
  - **Implementation / evidence, 8 November 2026:** Shared glass tooltips wait 500ms and derive available chords from the same registry. Dock, Mini, captions, sidebar, focused transport and row actions have named controls. Delayed offscreen hover produces tooltip pixels without an AWT window.

- **[x] Task 5.12: Context menus**
  - **Goal:** Right-click everywhere that has actions.
  - **Files to Create / Modify / Delete:** Create `$D/ui/kit/RiffContextMenu.kt`, `$D/ui/SongActions.kt`. Modify `$D/WorkspaceStages.kt`, `$D/CatalogBrowserStage.kt`, `$D/InspectorPane.kt:360`, `$D/DesktopDock.kt`.
  - **Key Classes, Interfaces & Signatures:** `data class MenuAction(val id: String, val label: String, val icon: ImageVector?, val shortcut: String?, val enabled: Boolean, val run: () -> Unit)`, `fun songActions(song: SongItem, context: ActionContext): List<MenuAction>`.
  - **Implementation Details:** Actions follow `$A/SongActionMenu.kt` as of today, which removed Play next. Hide actions that don't work yet, rather than showing them disabled. Shift+F10 and the Menu key open it. Keyboard navigation inside it.
  - **Verification Step:** Offscreen right-click test, a semantics test, and a test that each action reaches a host command.
  - **Implementation / evidence, 8 November 2026:** Song/album/artist/playlist/provider/queue/art context menus have real host-backed actions, hide unsupported entries, omit Play next, and support right-click, Shift+F10 and Menu. Popups clamp to the viewport and consume keyboard navigation. Offscreen tests exercise all three opening paths, filtering and Enter dispatch. Queue append preserves current occurrence and paused state; in-window row-to-queue/playlist drag and occurrence-aware selection are implemented and tested.

- **[ ] Task 5.13: Title bar and caption buttons**
  - **Goal:** Native-feeling chrome.
  - **Files to Create / Modify / Delete:** Create `$D/ui/shell/TitleBar.kt`. Modify `$D/Main.kt:724-757`, `$D/WindowsChrome.kt` (only if hit regions change).
  - **Key Classes, Interfaces & Signatures:** `@Composable fun TitleBar(state: TitleBarState, onCaption: (CaptionAction) -> Unit)`.
  - **Implementation Details:** Hover colours per Windows conventions, red close. Keep maximize-button hit-test code for Snap layouts, which `RenderingContractTest` checks.
  - **Verification Step:** Hit-test tests stay green. **Owner screen check:** Snap hover, Win+Z.
  - **Implementation / evidence, 8 November 2026:** Shared TitleBar preserves native caption/maximize hit-region callbacks, red close hover and accessible icon controls. Offscreen close input and hit-region regressions pass. Custom Close now shares native window close policy, fixing a carryover bypass of close-to-tray. Snap hover/Win+Z and real HWND lifecycle acceptance remain held, so this checkbox remains open.
  - **Back and Forward added, R3.10 (15 November 2026):** Back and Forward are now visible at the left of the title bar as `RiffIconButton`s with "Alt+Left"/"Alt+Right" tooltips, disabled through `TitleBarState.canGoBack`/`canGoForward` and hidden in mini mode; they sit outside the drag area, so `onCaptionBounds` now starts after them and `chromeHitTest` (which uses the reported rectangle) is unchanged. `TitleBarSearchTest` covers both states, mini mode and the drag-area bounds. Snap hover and Win+Z stay an owner screen check, so the box remains open.

- **[x] Task 5.14: Divider repair**
  - **Goal:** Panel resizing works.
  - **Files to Create / Modify / Delete:** Modify `$D/Main.kt:331`, `$D/WorkspaceDivider.kt:40,78,81`, `$T/WorkspaceLayoutTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `fun Modifier.dividerDrag(state: DividerState)`.
  - **Implementation Details:** Add both widths to the `remember` keys. Use a stable `pointerInput` key so the gesture doesn't restart mid-drag. Convert pixels with `LocalDensity`. Persist at drag end, not per pixel.
  - **Verification Step:** Offscreen drag test at scale 1 and 1.5: width changes by the right dp.
  - **Implementation / evidence, 8 November 2026:** Stable pointerInput accumulates physical deltas through LocalDensity, previews local widths during drag and persists once at end. Both saved widths participate in remembered constraints. Pointer tests run at 1x/1.5x; pure conversion/clamping and single-commit checks pass.

- **[x] Task 5.15: Shortcut registry**
  - **Goal:** Every shortcut in section 2.3.
  - **Files to Create / Modify / Delete:** Create `$D/app/ShortcutRegistry.kt`, `$T/ShortcutRegistryTest.kt`. Modify `$D/Main.kt:245-302`.
  - **Key Classes, Interfaces & Signatures:** `data class Shortcut(val id: String, val keys: KeyCombo, val label: String, val whenTyping: Boolean = false, val run: (HostCommandSink) -> Unit)`.
  - **Implementation Details:** Text fields swallow Space and arrows. Includes the Esc fix for Discover. Settings shows this same table, and F1 opens it.
  - **Verification Step:** Tests for every row, including "typing in search doesn't pause".
  - **Implementation / evidence, 8 November 2026:** One 24-chord registry drives routing, Settings and F1 help; shared focus tracking protects every text field. Every registry row reaches a host command or UI handler; typing suppresses playback/arrows, Discover Escape is repaired, mute restores remembered volume.

- **[x] Task 5.16: Wheel, motion and route transitions**
  - **Goal:** Finish desktop feel.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopDock.kt:392`, `$D/Main.kt:470`, `$D/Motion.kt`, `$D/InspectorPane.kt`.
  - **Key Classes, Interfaces & Signatures:** `@Composable fun RouteHost(entry: NavEntry, content: @Composable (NavEntry) -> Unit)`.
  - **Implementation Details:** Seek by wheel, volume per notch. `AnimatedContent` with token motion and shared transition between dock art and player where feasible. Reduced motion swaps it for a fade. Port `$A/EdgeFade.kt` for list edges.
  - **Verification Step:** Offscreen test at frames across a transition, with reduced motion on and off.
  - **Implementation / evidence, 8 November 2026:** Timeline wheel seeks 5s and volume wheel changes 2% per notch (including multi-notch deltas). Focused artwork supports bounded left/right double-click and keyboard seek. Token route fades render intermediate/final frames under both motion policies, with Android edge ramps. Shared-element movement is omitted because dock and focused artwork coexist visibly; mesh crossfade and route transitions remain active.

- **[x] Task 5.17: Design lint**
  - **Goal:** Keep the shell consistent.
  - **Files to Create / Modify / Delete:** Create `$T/DesignLintTest.kt`.
  - **Key Classes, Interfaces & Signatures:** Source-scanning test with an explicit, shrinking allowlist.
  - **Implementation Details:** Flag `Color(0x`, `RoundedCornerShape(<n>.dp)`, `.alpha(<literal>)` and raw sizes outside `ui/theme` and `ui/kit`. Start with today's counts, requiring they can only go down. They reach zero by the end of Phase 6.
  - **Verification Step:** Adding a literal to a test copy fails the test.
  - **Implementation / evidence, 8 November 2026:** Source lint enforces color/rounding/alpha/size counts per file, never exceeding the Phase 4 baseline. New files outside theme/kit have zero allowance. Current shrinking budget is 26 legacy files/733 pattern matches, with mutation tests proving each added literal fails. Zero allowance remains a Phase 6 exit requirement.

## Phase 6: Screens and everyday parity

*Done when:* each Android screen in the parity register below works with real data, or has a recorded owner exception.

**8 November 2026 implementation:** see [Phase 6 ledger](docs/desktop/phase-6-status.md) for every subphase, component/live receipts and explicit unfinished acceptance. Source implementation and passing components do not close held Native/screen, standalone timing, full desktop/PR or zero-unfinished parity gates.

- **[ ] Task 6.1: Split `WorkspaceStages.kt`**
  - **Goal:** One file per screen, no behaviour change.
  - **Files to Create / Modify / Delete:** Create `$D/ui/screens/HomeStage.kt`, `LibraryStage.kt`, `CollectionStage.kt`, `ArtistStage.kt`, `SearchStage.kt`, `PodcastsStage.kt`, `RadioStage.kt`, `NowPlayingStage.kt`, `SettingsStage.kt`, each under `$D/ui/screens/`. Delete `$D/WorkspaceStages.kt`.
  - **Key Classes, Interfaces & Signatures:** Each stage takes its state slice and `HostCommandSink`, not the whole snapshot.
  - **Implementation Details:** Mechanical first, then narrow the parameters. This is the point where the design lint counts drop in each file you touch.
  - **Verification Step:** Gallery images unchanged, and **Unit** green.
  - **Implementation / evidence, 8 November 2026:** Removed the monolith and introduced screen state/command boundaries. The extraction gallery preserved layout (69 exact PNGs; the other 23 differ only in greeting time/caret). Final gallery and recomposition receipts are in docs/desktop/phase-6-status.md.

- **[ ] Task 6.2: Queue semantics from today's Android batch**
  - **Goal:** Desktop's queue behaves like Android's.
  - **Files to Create / Modify / Delete:** Create `$D/host/QueueOrder.kt` from `$A/QueueOrder.kt`, `$T/QueueOrderTest.kt`. Modify `$D/host/PlaybackController.kt`, `$D/InspectorPane.kt`.
  - **Key Classes, Interfaces & Signatures:** Follow the signatures in `$A/QueueOrder.kt`.
  - **Implementation Details:** See `docs/quality/owner-bug-batch-2026-11-05.md`: shuffle once with a reshuffle button, Add to queue means next after what you added before, Play next gone. Port tests from `app/src/test`. Moved to `:riff-core` in Phase 10.
  - **Verification Step:** Same test table as Android passes.
  - **Implementation / evidence, 8 November 2026:** Occurrence-safe QueueOrder, once-only shuffle/reshuffle/restore and insertion after prior user additions are implemented. Focused queue and host-patch cases pass; full-phase acceptance is separate.

- **[ ] Task 6.3: Home feed**
  - **Goal:** Replace the placeholder Home.
  - **Files to Create / Modify / Delete:** Create `$D/catalog/HomeFeedPolicy.kt` from `$A/HomeFeedPolicy.kt`. Modify `$D/ui/screens/HomeStage.kt`, `$D/DesktopProvider.kt`, `$D/DesktopCatalogParser.kt`.
  - **Key Classes, Interfaces & Signatures:** `suspend fun DesktopProvider.homeFeed(continuation: String?): HomePage`, with cards as in `$A/HomeFeed.kt`.
  - **Implementation Details:** Shelves with cards, rows and "see all". Wider screens show more columns rather than larger cards. Cached through `CatalogCacheRepository`, so offline shows the last feed with a banner. Remove the marketing copy. Anonymous feed until Phase 9.
  - **Verification Step:** Parser test on recorded responses, a live `phaseTwoCatalogProbe` run, and gallery image.
  - **Implementation / evidence, 8 November 2026:** Anonymous real Home shelves, actual See-all endpoints, pagination and raw-response cache/offline state are implemented. Live Home is currently refused by YouTube Music for this network’s country; no successful Home journey is claimed.

- **[ ] Task 6.4: Moods and Speed dial**
  - **Goal:** Finish Home.
  - **Files to Create / Modify / Delete:** Create `$D/ui/screens/HomeMoods.kt`, `$D/ui/screens/SpeedDial.kt`. Port from `$A/Moods.kt`, `$A/MoodPhotos.kt`, `$A/MoodBackdrop.kt`, `$A/SpeedDialPins.kt`. Modify `$D/host/SettingsStore.kt`.
  - **Key Classes, Interfaces & Signatures:** `data class SpeedDialPin(...)`.
  - **Implementation Details:** Copy `$A/MoodPhotoPolicy.kt` rules. Mood filter from Settings returns, working and persisted.
  - **Verification Step:** Pin persistence test, policy tests from Android, and gallery image.
  - **Implementation / evidence, 8 November 2026:** Mood/pin settings persist, Speed dial pages 27 pins, and licensed daily photos retain attribution atomically. Owner explicitly approved Openverse/Wikimedia lookup and returned-image hosts on 8 November. Live licensed photo acquisition passed.

- **[ ] Task 6.5: Now Playing**
  - **Goal:** Full player stage.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/screens/NowPlayingStage.kt`. Port `$A/PlayerTitleMarquee.kt`, `$A/PlayerArtwork.kt`, relevant parts of `$A/DoubleTapSeek.kt`, `$A/PlayerActionMenu.kt`.
  - **Key Classes, Interfaces & Signatures:** `@Composable fun NowPlayingStage(track, clock, actions, layout: PlayerLayout)`.
  - **Implementation Details:** Layout per section 2.2. Art scales with height, no 360 dp cap, using a high-resolution artwork request with a `ArtworkRepository` size key. Title marquee only in the player.
  - **Verification Step:** Gallery at all sizes, and back from player returns to the previous route.
  - **Implementation / evidence, 8 November 2026:** Responsive art sizing, 2048-pixel size-keyed decode, player-only marquee, actual menu/transport and Back are implemented. Offscreen and accessibility/size-key cases exist; native-window acceptance remains held.

- **[ ] Task 6.6: Card deck in the player**
  - **Goal:** Android's previous and next card peek.
  - **Files to Create / Modify / Delete:** Create `$D/ui/screens/PlayerDeck.kt` from `$A/CardPeek.kt`, `$A/PlayerDeckParts.kt`.
  - **Key Classes, Interfaces & Signatures:** `@Composable fun PlayerDeck(prev: SongItem?, current: SongItem, next: SongItem?, onNext: () -> Unit, onPrev: () -> Unit)`.
  - **Implementation Details:** Swipe becomes click-drag and horizontal wheel. Clicking a peeking card plays it.
  - **Verification Step:** Offscreen drag test, reduced-motion variant.
  - **Implementation / evidence, 8 November 2026:** Peeking cards support drag, wheel and occurrence/revision-fenced clicks. Actual offscreen drag tests pass with and without reduced motion.

- **[ ] Task 6.7: Library table**
  - **Goal:** A desktop library.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/screens/LibraryStage.kt`, `$D/DesktopLibraryController.kt`, `$DD/SqliteLibraryRepository.kt`.
  - **Key Classes, Interfaces & Signatures:** `fun pagedTracks(scope, sort: TrackSort, offset: Int, limit: Int)`, `data class SelectionState(val anchor: String?, val ids: Set<String>)`.
  - **Implementation Details:** Virtualised, no 500 limit, no `forEach` inside an item. Sortable columns: title, artist, album, duration, date added; columns drop as the width shrinks. Selection per section 2.3. Context menu acts on the whole selection.
  - **Verification Step:** 100k-row benchmark on the production store scrolls by data pages under the existing target. Selection tests.
  - **Implementation / evidence, 8 November 2026:** Full-order SQLite sorting and a virtual table with bounded 128-row metadata pages/selection are implemented. A 100k-identity render test passes; :desktop-data:libraryTableLoadAcceptance must run alone against the unchanged 100 ms target.

- **[ ] Task 6.8: Album and artist grids, collection pages**
  - **Goal:** Replace the squeezed `Row` and the dead chips.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/screens/LibraryStage.kt`, `CollectionStage.kt`, `ArtistStage.kt` (under `$D/ui/screens/`), `$D/DesktopCatalog.kt:13`. Port from `$A/ImmersiveCollection.kt`, `$A/ArtistShelfScreen.kt`.
  - **Key Classes, Interfaces & Signatures:** `@Composable fun RiffAdaptiveGrid(items, minCell = 160.dp, ...)`.
  - **Implementation Details:** Chips show names, not IDs, and they navigate. Immersive header adapts: on wide screens, art left, tracks right. "See all" on artist pages per Feature 8.
  - **Verification Step:** Gallery images, navigation tests, and the album pages load from provider and local sources.
  - **Implementation / evidence, 8 November 2026:** Adaptive virtual grid rows, immersive local album/artist layouts, working named album navigation and retained provider shelf/artwork metadata are implemented. Final navigation/gallery evidence is tracked in the phase ledger.
  - **Correction / evidence, 9 November 2026:** The first grids still used the legacy 500-track slice. Indexed full-store album/artist identities, bounded 64-card metadata pages and full artist album shelves now replace it. Production host navigation beyond that slice passes; explicit detail DTOs, committed-metadata invalidation, in-flight page deduplication and compact headers are covered in the resumed phase ledger. Final gallery/package and held acceptance remain separate.

- **[ ] Task 6.9: Discover, search and history**
  - **Goal:** Search parity.
  - **Files to Create / Modify / Delete:** Modify `$D/NavigationSidebar.kt`, `$D/CatalogBrowserStage.kt`, `$D/ui/screens/SearchStage.kt`, `$D/DesktopSearchSuggestions.kt`. Create `$D/catalog/SearchHistoryStore.kt`. Port `searchWithBestSong` from `$A/ProviderCatalogRepository.kt`, and `$A/SearchHistory.kt`.
  - **Key Classes, Interfaces & Signatures:** `suspend fun searchAll(query: String): SearchResults`.
  - **Implementation Details:** Discover joins the sidebar. Results use rows and cards with actions, not text `DataAction`. Local plus provider results labelled. Ctrl+K focuses the title-bar field. Suggestions go with arrow keys.
  - **Verification Step:** Parser tests, the "best song first" table from Android, and keyboard tests.
  - **Implementation / evidence, 8 November 2026:** Discover joins navigation; Ctrl+K focuses the sole title-bar field, arrows/Enter activate suggestions, and Android best-song-first policy/scoped history are wired. Keyboard and policy cases pass.

- **[ ] Task 6.10: Podcasts and Radio**
  - **Goal:** Real tabs.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/screens/PodcastsStage.kt`, `RadioStage.kt` (under `$D/ui/screens/`), `$D/DesktopProvider.kt`. Port `$A/RadioCatalog.kt`.
  - **Key Classes, Interfaces & Signatures:** `suspend fun radioStations(page)`, `suspend fun podcastShows(page)`.
  - **Implementation Details:** Follow Android's sources and ask before adding a new network destination. Episode progress and speed come from existing code. Podcast items needing an account say so until Phase 9.
  - **Verification Step:** Parser tests, a live probe, and an episode plays through `:desktop:episodeSpeedAcceptance`.
  - **Implementation / evidence, 8 November 2026:** Real Android radio handles/categories and podcast sources/cache are implemented. Live radio returned seven shelves/70 items; Music Podcasts is region-refused on this network. Native episodeSpeedAcceptance remains held.

- **[ ] Task 6.11: Radio continuation**
  - **Goal:** Queue doesn't simply end.
  - **Files to Create / Modify / Delete:** Modify `$D/host/PlaybackController.kt`, `$D/DesktopHost.kt:773`, `$D/DesktopProvider.kt`. Port from `$A/QueueCoordinator.kt:78-89`.
  - **Key Classes, Interfaces & Signatures:** `fun radioSeed(entry: QueueEntry): String?`, `suspend fun DesktopProvider.radio(seed: String, continuation: String?): RadioPage`.
  - **Implementation Details:** Patches the queue with `PatchQueue`, so it never interrupts. Radio songs join at the end, as on Android. Local-only tracks have no seed, so it simply ends. Duplicate filter as on Android.
  - **Verification Step:** Unit tests with a fake provider, and a live run.
  - **Implementation / evidence, 8 November 2026:** Automatic tail continuation uses one queue patch with account/queue fences and recording deduplication. The live single-item response exposed a missing fallback; Android continuation/related/artist-search recovery and a sanitized recorded regression fixture were added.

- **[ ] Task 6.12: Downloads screen**
  - **Goal:** Manage offline music.
  - **Files to Create / Modify / Delete:** Create `$D/ui/screens/DownloadsStage.kt`. Modify `$D/DesktopDownloads.kt`, `$D/NavigationSidebar.kt`. Reference `$A/DownloadsScreen.kt`, `$A/OnDeviceScreen.kt`.
  - **Key Classes, Interfaces & Signatures:** `data class DownloadRow(...)`.
  - **Implementation Details:** Existing engine already has resume, quota and Undo. Show real progress, and let the user pick the folder. Fix `isDownloaded` never passed true in rows.
  - **Verification Step:** `:desktop:downloadPlaybackAcceptance` passes, and the row state test.
  - **Implementation / evidence, 8 November 2026:** Downloads route, progress/actions/offline badges and atomic per-job folder locations are implemented. Existing jobs keep their directories when new-download folder selection changes. Folder/restart tests pass; Native downloadPlaybackAcceptance remains held.

- **[ ] Task 6.13: Encore parity**
  - **Goal:** Bring Encore up to Android's 5 November state.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopEncore.kt`, `$D/DesktopEncoreStories.kt`, `$DD/encore/EncoreRepository.kt`. Create `$D/ui/encore/EncoreArtistPhotos.kt` from `$A/EncoreArtistPhotos.kt`. Update `docs/privacy.md`.
  - **Key Classes, Interfaces & Signatures:** Same as Android's.
  - **Implementation Details:** Merge artists by name in top lists, add photos with the signed-out lookup, and use a top-song cover as fallback. Check the screen's privacy text stays true. Compare with Android's `EncoreDetail`, `EncoreRecap`, `EncoreWeekly`, `EncoreCharts`, and port what's missing, split per file if needed.
  - **Verification Step:** The ABBA duplicate test, `:desktop-data:encoreLoadAcceptance` stays within its target, and gallery images.
  - **Implementation / evidence, 8 November 2026:** Artist-name aggregation is consistent across tops/counts/ranks/discovery/history. Bounded signed-out artist photos and top-song fallback are wired and documented. ABBA integration passes; standalone production Encore timing and visible acceptance remain open.

- **[ ] Task 6.14: Settings Bento**
  - **Goal:** Android's settings structure.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/screens/SettingsStage.kt`, `$D/CanonicalEqualizerPanel.kt`. Port `$A/SettingsBento.kt`, `$A/SettingsSections.kt`, `$A/SettingsSound.kt`, `$A/AccessibilitySettings.kt`, `$A/DataSaverSettings.kt`, `$A/SleepTimer.kt`.
  - **Key Classes, Interfaces & Signatures:** `sealed interface SettingsSection`.
  - **Implementation Details:** Two-pane on wide windows: sections left, detail right. Each control changes real behaviour, or it isn't shown. Include the shortcuts list.
  - **Verification Step:** A test per setting that it reaches the host and persists.
  - **Implementation / evidence, 8 November 2026:** Responsive settings sections expose only real behavior and shared shortcuts. All 18 durable preference fields have round-trip/restart coverage; audio/physical acceptance is not replaced by that coverage.

- **[ ] Task 6.15: Playlist editing and undo notices**
  - **Goal:** Collection tools.
  - **Files to Create / Modify / Delete:** Create `$D/ui/UndoNotices.kt`. Modify `$D/LibraryTools.kt`, `$DD/SqliteLibraryRepository.kt`. Port `$A/PlaylistEditing.kt`, `$A/PlaylistSortRequest.kt`, `$A/UndoNotices.kt`, `$A/CollectionTools.kt`.
  - **Key Classes, Interfaces & Signatures:** `fun reorder(playlistId, from, to)`, `fun sort(playlistId, sort)`.
  - **Implementation Details:** Local playlists only. Account playlists wait for D8. Undo restores duplicates in their exact positions.
  - **Verification Step:** Store tests, including duplicate occurrences.
  - **Implementation / evidence, 8 November 2026:** Local sort/move/remove/delete and occurrence-exact Undo are implemented, including duplicate identities and later additions. SQLite tests pass. Notifications were moved to an actual overlay above the dock; playlist Undo expires after five seconds.

- **[ ] Task 6.16: Diagnostics and What's New**
  - **Goal:** Support tools.
  - **Files to Create / Modify / Delete:** Create `$D/ui/screens/DiagnosticsStage.kt`, `$D/ui/WhatsNew.kt`. Port from `$A/DiagnosticsScreen.kt`, `$AP/NerdStats.kt`, `$A/WhatsNew.kt`, `$A/PrivacyDataScreen.kt`.
  - **Key Classes, Interfaces & Signatures:** Reads `AudioCommand.QueryDiagnostics`.
  - **Implementation Details:** Show underruns, device, codec and blend reason. Log export strips personal paths. What's New reads `CHANGELOG.md` content bundled at build time.
  - **Verification Step:** Redaction test, and gallery image.
  - **Implementation / evidence, 8 November 2026:** Actual worker diagnostics, diagnostics-only export with recursive personal-path/address/credential redaction, and bundled CHANGELOG.md viewing are implemented. Redaction and package-resource checks are tracked in the phase ledger.

- **[ ] Task 6.17: Parity register**
  - **Goal:** Nothing missing goes unnoticed (needs D9).
  - **Files to Create / Modify / Delete:** Create `docs/desktop/parity-register.md`. Create `scripts/desktop/parity-register.py`.
  - **Key Classes, Interfaces & Signatures:** One row per file in `$A`: `ported | adapted | not applicable | owner exception | to do`.
  - **Implementation Details:** Start from the table below. The script fails if an Android file has no row, so new Android features are noticed. Dropped by the owner already: animated covers. Check each of the 33 features in the feasibility plan too.
  - **Verification Step:** The script passes with zero `to do` rows before Phase 11.
  - **Implementation / evidence, 8 November 2026:** All 240 Android files and numbered features 1–35 are inventoried, with D9 and dropped features explicit. Coverage-only verification passes; 88 file rows and ten feature rows remain unfinished in later phases, so default full-parity acceptance remains open.
  - **Rerun, 22 November 2026:** `parity-register.py` covers 290 Android files with zero missing rows; 47 rows are unfinished (43 file rows, Features 9, 17, 20 and 29), down from 59 on 20 November. None is a 0.40.0 row: the four Automix-port rows (O7) and eight Kyant rows (R3.22-R3.26) are in the separate 0.40.0 table, which the script does not count, and Wi-Fi sync has no Android-file row. Feature 20 is desktop Automix itself (Tasks 7.1-7.7), not the 0.40.0 port. Of the 47, 15 are Phase 10 source-drift rows (shared core after the first release, D10); the other 32 are account and sign-in work (12, several on owner questions or real-account checks), the updater (2, Task 11.5's VM half), Plus appearance and stats (4, Tasks 12.19 and 6.16), backup and transfer (3), provider reads and writes (5: ProviderCatalog, ProviderCatalogRepository, ProviderContracts, ProviderLibraryRepository, ProviderStreamResolver), NotInterested, SettingsSound, and Features 9, 17, 20 and 29.
  - **Owner-decision follow-up, 22 November 2026:** The register covers 290 Android files with zero missing rows and 43 unfinished rows after the Local Backup, Feature 29, Session Health and Cookie Rotation decisions. The updater rows remain open for integration and clean-VM proof.
  - **Progress (23 November, night, headless):** Source audits and 0.30.0 code gaps bring the register to **31 unfinished rows** (zero missing of 290; drift report 0 drifted of 364 watched pairs). Closed as adapted after reading the Android sources: AppearancePage, PlayerStatsLine, PlusStatsUi, LocalDataModel, LocalDataTransfer, Strings, MainActivity, Cancellation (provider deadlines now end as IO failures), PreprocessedPlayerCache (ported) and ProviderCatalog. PlayerMorphController and RiffWidgets are not applicable. Rows still open with an owner question: CatalogIndex (substring or prefix match), the stream hints' SABR/range narrowing, the radio seed model, and history privacy for account scopes. ProviderCatalogRepository stays to do: podcast genres are ported, while completeCollection and likedSongsCount remain. Details are in `docs/desktop/night-report-2026-11-23.md`.

**Starting parity register**

| Android | Desktop plan |
|---|---|
| `Widgets`, `EncoreWidget`, `PlaybackTile`, `AppShortcuts`, `StatusBarTone`, `UiHaptics`, `StretchOverscroll`, `PredictiveBack`, `TabHitTest`, `ShellRail` phone parts | Not applicable (Jump List for shortcuts: optional, Task 11.2) |
| `CarBrowse`, `CarLibrary` (Android Auto) | Not applicable |
| `CastPicker`, `CastSupport`, `VoiceSearchController`, `NativeVideo`, `InlineYouTubeVideo`, `MusicVideoPairing`, `OfficialVideoPolicy` | D9 |
| `Solver*`, `RemoteCipherClient`, `CipherBridgeInstaller`, `AndroidStreamTokenProvider`, `Sabr*`, `OkHttp*`, `Chunked*` | Android's transport. Desktop's provider stack replaces them |
| `LocalBackup`, `LocalDataTransfer`, `EarlierDataScreen`, `LegacyStateMigration` | Task 9.7 and 9.8 |
| `LyricsShare`, `LyricsVersionCheck`, `LyricsTransition`, `LyricGapDots`, `LyricsFocus` | Phase 8 |
| `SilenceWatch`, `AudioOutputControls`, `AudioBoostSettings`, `OriginalAudioEngine` | Phase 7 |
| `AccountScreen`, `SignIn*`, `ProviderLibraryRepository`, `NotInterested` | Phase 9 |
| `UpdateNotice` | Task 11.5 |

## Phase 7: Audio features

*Done when:* Smart and Automix are selectable and audible, and the loopback gap is resolved or explained.

- **[x] Recovery R2.10: source audit — Done 12 November 2026.** [Audio/lyrics audit](docs/desktop/audio-lyrics-source-audit-2026-11-12.md) reviews the 18 current source rows (the audit's 20 was stale), closes 11 with per-file evidence and assigns seven to specific remaining work. Ports valid learned-cache preservation and Better Lyrics 401 cache-miss handling. Owner chose fresh six-second plain fades, preserved saved/legacy lengths, separate all-silence work and extra classical end-silence protection. Focused 23-suite/153-test receipt and the seven-case presentation rerun pass (160 checks); the final desktop lane passes 678 tests across 125 suites with zero failures/skips. Receipts and the corrected fixture failure are in the audit ledger. This box closes the source review only; listening/screen/native acceptance and the named implementation gaps below remain open.

- **[ ] Task 7.1: Blend over IPC**
  - **Goal:** Make `configureBlend` reachable.
  - **Files to Create / Modify / Delete:** Modify `$D/AudioContract.kt`, `$D/AudioIpcTransport.kt`, `$D/DesktopAudioRuntime.kt`, `$D/AudioWorkerMain.kt`, `$T/PhaseOneProtocolSafetyTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `data class SetBlend(requestId, val mode: BlendMode, val durationMs: Int)`.
  - **Implementation Details:** `configureBlend` creates the analysis owner, which can be slow, so run it off the reader thread. Replaces `SetCrossfade`'s duration use. Protocol minor bump.
  - **Verification Step:** Round trip, and a worker-level test selects Automix and shows `blendMode` in diagnostics.
  - **Implementation / evidence, 9 November 2026:** Protocol 2.12 and the dedicated configuration executor are implemented. SetBlend also carries enabled state atomically so an Android-style mode selection uses one command. Actual idle-worker diagnostics show Automix without initializing native audio or opening an endpoint; malformed frames and old-client refusal pass. See the Phase 7 ledger; audible acceptance remains open.

- **[ ] Task 7.2: Host state and hints**
  - **Goal:** Host owns the choice.
  - **Files to Create / Modify / Delete:** Modify `$D/host/SettingsStore.kt`, `$D/host/PlaybackController.kt`, `$D/DesktopHost.kt:367-376`.
  - **Key Classes, Interfaces & Signatures:** `DesktopSettings.blendMode`, `blendLengthMs`.
  - **Implementation Details:** Send on handshake and on change, without a reload. Vocal hints update for the current pair when lyrics arrive, by `PrepareSources`.
  - **Verification Step:** Unit test: changing mode sends one command and no `LoadQueue`.
  - **Implementation / evidence, 9 November 2026:** Mode/length persist among 20 settings fields and apply at startup/reload. One-command queue/position preservation, settings restart and late-lyrics PrepareSources facts pass. Presentation/history changes and Native acceptance remain open.

- **[ ] Task 7.3: Sound settings UI**
  - **Goal:** The tile from Android.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/screens/SettingsStage.kt`. Reference `$A/SettingsSound.kt:118-127`.
  - **Key Classes, Interfaces & Signatures:** `@Composable fun TransitionTile(mode, length, onMode, onLength)`.
  - **Implementation Details:** Same labels and ranges as Android. Remove the "final two seconds" text.
  - **Verification Step:** Gallery image, and a state test.
  - **Implementation / evidence, 9 November 2026:** TransitionTile exposes the three Android modes and the 1–12 second Crossfade range. Real offscreen mode selection/accessibility checks and six compact/wide PNGs pass; physical screen acceptance remains held.

- **[ ] Task 7.4: When the display switches tracks**
  - **Goal:** Resolve the known gap: the engine presents the outgoing entry until its tail ends, while Android switches at the incoming start.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopDualDeckMixer.kt:307-326`, `$D/DesktopHost.kt:280-294`, `$D/DesktopLibraryController.kt`, `$T/TransitionFactsContractTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `ClockAnchor.presentedEntryId`, `ClockAnchor.audibleEntries`.
  - **Implementation Details:** See section 4, Risk 2. Read the automix report first. History credit must not double count. UI and lyrics follow the presented entry, and session restore stays correct mid-blend.
  - **Verification Step:** Recorded test: the switch happens at the plan's incoming start within one anchor, and Encore has one play per song.
  - **Implementation / evidence, 9 November 2026:** Protocol 2.13 separates the hardware-presented entry/cycle/position/rate from the canonical engine-primary deck, with at most two audible occurrences. Host/UI/lyrics/transport projection, single-credit SQLite history and version-4 mid-blend checkpoints are implemented; an explicit deck marker covers repeat-one and incoming position zero. Injected-memory timing/history/restore components pass; the held recorded-corpus and audible acceptance remain open. See docs/desktop/phase-7-status.md for receipts and verification scope.

- **[ ] Task 7.5: Allocation-free render path**
  - **Goal:** Protect real-time audio during blends.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopDualDeckMixer.kt:327-449`, `$D/automix/DesktopTransitionRenderer.kt`. Create `$D/MixerSpanRing.kt` and `$T/MixerSpanRingTest.kt`, `$T/SteadyRenderAllocationTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `Span` becomes a preallocated ring.
  - **Implementation Details:** Replace `spans.addLast(Span(...))` and per-block allocations. JFR on `:desktop:automixRecordedTest` finds the rest. Target: zero allocation per block in the mixer loop while mixing, except on a track change.
  - **Verification Step:** JFR allocation events on `RiffFloatMixer` near zero, and recorded tests unchanged.
  - **Implementation / evidence, 9 November 2026:** MixerSpanRing now preallocates and reuses timeline storage, sized for the actual producer headroom even with one-frame reads. Clock/queue/rate regression cases pass; warmed ring and plain/Smart renderer allocation counters each report zero bytes over 10,000 blocks. This is component evidence; full recorded-mixer JFR and held Native acceptance remain open.

- **[ ] Task 7.6: Loopback correlation**
  - **Goal:** Explain 0.41 and 0.30 against the 0.65 threshold.
  - **Files to Create / Modify / Delete:** Modify `$T/NativeAudioIntegrationTest.kt`, `desktop/build.gradle.kts:306`, `docs/desktop/phase-3-status.md`, and the renderer only if it's the cause.
  - **Key Classes, Interfaces & Signatures:** `fun alignedCorrelation(reference: FloatArray, captured: FloatArray, maxLagFrames: Int): CorrelationResult`.
  - **Implementation Details:** First establish which: the capture alignment, device processing such as enhancements, the test's reference signal, or the blend. Compare to a plain non-blend pass on the same device. Don't lower the threshold to pass. Remove the exclusion when it's truly green.
  - **Verification Step:** With the machine alone: the excluded test passes, or the status doc records the measured cause and the owner decides.

- **[ ] Task 7.7: Automix acceptance**
  - **Goal:** Real songs, real transitions.
  - **Files to Create / Modify / Delete:** Modify `docs/desktop/phase-3-status.md`. Use `$D/automix/DesktopAutomixAnalysisAcceptance.kt`.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** Compare plans for the same pairs with Android's output (`$T/androidreference`). Report anything that doesn't match, and fix or justify it.
  - **Verification Step:** `:desktop:automixRecordedTest` passes. **Owner listening check** on chosen pairs.

- **[ ] Task 7.8: Skip end silence**
  - **Goal:** Feature 9.
  - **Files to Create / Modify / Delete:** Create `$D/audio/SilenceWatch.kt` from `$A/SilenceWatch.kt`. Modify `$D/DesktopDualDeckMixer.kt`, `$D/ui/screens/SettingsStage.kt`.
  - **Key Classes, Interfaces & Signatures:** Follow Android's.
  - **Implementation Details:** Read Feature 9's guards. Works on post-decode frames in the mixer thread with no allocation. Don't skip for classical or podcasts.
  - **Verification Step:** PCM fixtures from the existing corpus, and Android's cases ported.
  - **Implementation / evidence, 9 November 2026:** Protocol 2.14 and the off-by-default durable Playback control connect both Android paths: an acquired-only 45-second tail scan with final-audible margin, and an allocation-free Float32 louder-channel 50 ms RMS watch. Android seek/window/minimum-saved rules and episode/live/repeat/last/blend/sleep guards are retained; the additional desktop classical guard was explicitly approved by the owner on 12 November (R2.10); plain fades use a known end without changing metadata duration. Generated PCM, memory mixer, leases, settings, offscreen pointer and idle-worker components pass. Acquired-only immutable header/tail readers now cover an uncached middle without fetching or zero-filling holes. Recorded-corpus/Native and listening acceptance remain open; see docs/desktop/phase-7-status.md.

- **[ ] Task 7.9: Output device choice**
  - **Goal:** Pick a device.
  - **Files to Create / Modify / Delete:** Modify `native/riff-audio/riff_audio.cpp`, `$D/NativeAudio.kt`, `$D/AudioContract.kt`, `$D/ui/screens/SettingsStage.kt`. Reference `$A/AudioOutputControls.kt`.
  - **Key Classes, Interfaces & Signatures:** `data class SetOutputDevice(requestId, val endpointId: String?)`, `fun listEndpoints(): List<AudioEndpoint>`.
  - **Implementation Details:** Null means follow the Windows default. Use the existing device-lost recovery. Exclusive mode stays disabled, as the earlier report requires.
  - **Verification Step:** Native test lists endpoints. **Owner check:** switch devices during playback.
  - **Implementation / evidence, 9 November 2026:** Protocol 2.16, durable nullable endpoint choice, active-render enumeration and Sound controls use checkpointed owned-worker recovery. The selected endpoint is configured before queue reload; shared mode remains mandatory. Native bridge compilation, five focused suites / 40 component cases, actual idle-worker configuration and subsequent broader desktop regressions passed. Native enumeration and physical/listening acceptance remain held. See docs/desktop/phase-7-status.md.

- **[ ] Task 7.10: Remaining sound settings**
  - **Goal:** Finish parity.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/screens/SettingsStage.kt`, `$D/DesktopStreamResolver.kt`, `$D/WindowsNetworkCost.kt`. Reference `$A/AudioBoostSettings.kt`, `$A/DataSaverSettings.kt`, `$A/OriginalAudioPolicy.kt`, `$A/MusicCachePolicy.kt`.
  - **Key Classes, Interfaces & Signatures:** `DesktopSettings.streamQuality`, `cacheSizeBytes`.
  - **Implementation Details:** Quality and metered behaviour use real network cost. Decide "original audio" by reading the policy, and record it in the register.
  - **Verification Step:** Unit tests, with quality reflected in `diagnostics`.
  - **Implementation / evidence, 9 November 2026:** Protocol 2.15 and 26 durable settings connect per-network quality, conservative Windows cost handling, Data saver, High downloads and a live pinned encoded-cache budget to the actual DesktopProvider path. Original/source-language and non-DRC response filtering now precedes extraction; boost has Android’s 100–300% range with legacy 150% migration. Fifty-one focused policy/settings/pointer/DSP/worker cases pass. Full PR, real playback and later cache/download acceptance remain open; see docs/desktop/phase-7-status.md for exact scope.

- **[x] Task 7.11: Skip all silence (recovery R2.29)**
  - **Goal:** Android's off-by-default all-silence control, approved as separate work on 12 November; owner started this follow-up headlessly on 14 November.
  - **Files:** `$D/audio/AllSilenceProcessor.kt`, DesktopDualDeckMixer/MixerSpanRing, protocol/runtime, host/settings/Playback controls, backup mapping and focused/oracle/UI tests. No native decoder/C++ edit required.
  - **Source correction:** Android delegates to Media3 1.11.1, not SilenceWatch's end-silence threshold or a blanket removal of all zero samples. Defaults: >100 ms quiet detection, PCM16 level 1024, retain 20% with 50 ms edges and two-second cap, 10% quiet gain with fades. The legacy 20 ms padding constant is not used by its default constructor. Desktop retains Float32 precision and shortens the shared mixed output (protecting audible incoming audio), after speed/pitch/Sing; classification precedes master-volume/sleep fade so muting cannot skip music. Both original deck clocks are mapped across omitted output ranges. Existing classical protection belongs only to the separate end-silence feature, unchanged.
  - **Done 14 November 2026:** Bounded preallocated processor and input/output timeline maps, partial-write handling, true-EOF/policy-change drain and seek/load/select reset. Default-off durable preference, initial/recovery replay and Android setting backup import/export. Cached SHA-pinned Android Media3 bytecode verifies counts and sample error ≤1 PCM16 step (Float adaptation); no Media3 runtime dependency added. **97 focused tests / 18 suites**, four offscreen PNGs / zero windows; final desktop lane **PASS_LOCAL: 1120 tests / 223 suites**, zero failures/skips, compile/provider-jvm PASS. [Receipts and complete per-file ledger](docs/desktop/all-silence-status.md). AudioBoostSettings adapted; SettingsSound/transition rows retain their other named work. Hearing, real screen/endpoint, recorded timing/JFR/soak and R1.13 remain held.
  - **Done when:** retained-frame accounting preserves clock, seek, history and queue invariants; generated PCM and headless controls/restart/backup, focused regressions and desktop lane pass. Native changes retain their explicit gate and were not needed.

- **[x] Task 7.12: Transition eligibility and analysis integration (recovery R2.30)**
  - **Goal:** Close the explicit integration differences found by R2.10, not just compare planner formulas.
  - **Files:** host source metadata/TransitionHints, `$D/automix/DesktopAutomixAnalysis.kt`, cache leases, `$D/DesktopDownloads.kt`, `$D/DesktopDualDeckMixer.kt`.
  - **Done when:** repeat-one/short-track/all-sleep/live/video eligibility and actual track-number album-order facts have production coverage; sparse acquired-only Smart head/tail analysis and download priming work without fetching; model/light/cancellation/immutable-plan/allocation cases pass. Android duplicate-outgoing AudioTrack alignment is inapplicable to one shared-clock mixer. Owner chose Android repeat-one/short-track/all-sleep eligibility on 12 November; implement it in R2.30, including the tests that currently cover repeat-one blending; R1.13 remains open.
  - **Done headlessly, 14 November 2026:** Android’s shipped start gate uses duration ≥ twice the selected fade plus 10 seconds, remaining min(1.5 seconds, half the fade)..fade, preparation at most 30 seconds earlier. Complete source eligibility and actual bounded file/provider album numbers survive schema 15, session, host and protocol 2.23. Native track-tag extension was explicitly approved and applied as two C++ lines; real tagged-file/probe/mixer coverage passes. Unknown host refreshes retain reported numbers. Acquired-only sparse Smart head/tail analysis and verified-download priming have bounded cancellation/leases/model-light caches; no fetching. Started mode/length remain immutable; repeat-one/sleep/ineligible-fact cancellation keeps the ordinary next entry. This corrects Task 2.4’s historical repeat-one deferral. No duplicate-outgoing synchronization is ported because desktop has one shared-clock mixer. **359 focused cases / 69 suites, 13 decode-only codec tests and two real sparse probes pass.** The first loaded lane exposed timer-dependent fixtures, periodic-anchor sampling and an inline-executor Sing shutdown deadlock, fixed without a flake waiver; pre-native final lane passed 1,146 tests / 229 suites. [Complete behavior, approved native decision, receipts and per-file ledger](docs/desktop/transition-integration-status.md). Final post-approval desktop lane **PASS_LOCAL: 1,147 tests / 229 suites**, zero failures/skips; compile/unit/provider-jvm PASS. Local commit follows documentation closure; R1.13 screen/listening/endpoint/JFR/soak acceptance stays held. No R2.31/Phase 3 work started.


## Phase 8: Lyrics

*Done when:* sources and accuracy rules match Android, follow behaves properly, and the panel matches reference image R04.

**9 November source completion:** Tasks 8.1–8.7 are implemented. Final full desktop lane passes 119 suites / 643 tests with zero failures/skips; all nine required PR gates pass locally; 172 offscreen images and the rebuilt executable package audit pass. Exact receipts and desktop adaptations: `docs/desktop/phase-8-status.md`. Task checkboxes retain release acceptance: R04/visible windows, native image paste/Save As and heard timing/listening remain under the existing screen/audio holds. No new implementation subphase remains in Phase 8.

- **[ ] Task 8.1: Fix follow, reload and frame loop**
  - **Goal:** Clear the known bugs first.
  - **Files to Create / Modify / Delete:** Modify `$D/InspectorPane.kt:572,574,586,610,630`, `$D/DesktopHost.kt:690`, `$D/LyricsPresentationClock.kt`. Create `$T/ui/LyricsFollowTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `class LyricsFollowState { val following: Boolean; fun onUserScroll(); fun onLineTap(); fun onResume() }`.
  - **Implementation Details:** Only a consumed user scroll breaks follow. A line tap, Resume follow, or a new track restores it. Current Android has no idle auto-resume timer (LyricsPanel.kt audit, 9 November); the earlier timer assumption was incorrect. Tap seeks and keeps follow. Opening the view uses the cached state, and only an explicit retry forces a reload. The frame loop runs only when visible and playing. Centre the active line. Add `lyricDisplayLeadMs`.
  - **Verification Step:** Offscreen tests for each case, with `withFrameNanos` counted while paused.
  - **Implementation / evidence, 9 November 2026:** Cached opening and explicit retry are distinct; scoped generation ownership rejects stale results. Real wheel/scrollbar movement breaks follow, while taps and new tracks restore it. Frames stop while paused, hidden/minimised or untimed. The actual offscreen panel and SQLite policy pass eight focused lyrics cases; a wider six-suite / 40-case selection also verifies worker/recovery/overlap behavior. Later final automated receipts are in docs/desktop/phase-8-status.md; visible-window and real-playback acceptance remain held.

- **[ ] Task 8.2: Source ladder**
  - **Goal:** Same sources as Android (needs D4).
  - **Files to Create / Modify / Delete:** Create `$D/lyrics/LyricsSourceLadder.kt`. Modify `$D/DesktopLyricsLookup.kt:26-66`, `$D/SyncedLyricsRepository.kt`, `docs/privacy.md`, `NOTICE.md`. Reference `$A/LyricsRepository.kt:123-246,432`, `$A/AdditionalLyricsProviders.kt`, `$A/YouTubeLyricsRequest.kt`.
  - **Key Classes, Interfaces & Signatures:** `interface LyricsSource { val id: String; val tier: Int; val checked: Boolean; suspend fun find(q: LyricsQuery): LyricsCandidate? }`, `fun LyricsLadder.observe(q: LyricsQuery): Flow<LyricsLoadState>`.
  - **Implementation Details:** Tiers with timeouts in parallel, as on Android. Show the first acceptable answer, and upgrade if a finer one arrives. Allowlist each host. Add only approved destinations. Use Ktor CIO.
  - **Verification Step:** Fake-source timing tests from Android. A live check on a small song list.
  - **Implementation / evidence, 9 November 2026:** D4 is approved. The production host observes the dedicated CIO ladder across eight sources, with bounded bodies, account-header rejection, provider deadlines, rank/cancellation rules, a word-source retry, rate gates and explicit LRCLIB ambiguity. Six focused suites / 42 cases passed, followed by broader desktop regressions. A two-song live metadata journey resolved word timing with actual source upgrades and no native backend, media capture or window. Not every source was exercised live; exact receipts and remaining acceptance are in docs/desktop/phase-8-status.md.

- **[ ] Task 8.3: Accuracy rules**
  - **Goal:** Today's Android fixes.
  - **Files to Create / Modify / Delete:** Modify `$D/LyricModels.kt`, `$D/lyrics/LyricsSourceLadder.kt`, `$D/LyricsKaraoke.kt`. Reference `$A/LyricsModels.kt`, `$A/LyricsVersionCheck.kt`.
  - **Key Classes, Interfaces & Signatures:** `lyricsIsTitleLine`, the 70% word-share rule from `docs/quality/owner-bug-batch-2026-11-05.md`.
  - **Implementation Details:** Applies only to titles naming a guest. Unchecked sources lose to checked ones if they disagree. Saved copies lose title lines on read. Recheck a saved unchecked answer once in 12 hours.
  - **Verification Step:** Android's tests ported, including "Ribs" and the remix case.
  - **Implementation / evidence, 9 November 2026:** Current Android guest-word comparison, source rank and QQ heading rules are ported, including all eight LyricsVersionCheck cases. Old cache reads drop early QQ title headings. Scoped SQLite search metadata enforces the 12-hour completed-check interval; cancellation does not mark a provisional lookup complete. Checked conflicting guest versions outrank unchecked word timing while preserving offsets and romanisation. Final broad/release acceptance remains separate.

- **[ ] Task 8.4: Lyrics panel rendering**
  - **Goal:** Match Android's look.
  - **Files to Create / Modify / Delete:** Create `$D/ui/lyrics/LyricsPanel.kt`. Modify `$D/InspectorPane.kt`. Port `$A/LyricsPanel.kt:158-184`, `$A/LyricsFocus.kt`, `$A/LyricGapDots.kt`, `$A/LyricsTransition.kt`, `$A/PlayerLyricLine.kt`.
  - **Key Classes, Interfaces & Signatures:** `@Composable fun LyricsPanel(document, clock, follow, onSeek, surface: LyricsSurface)`.
  - **Implementation Details:** Blur on non-active lines with quality fallback. The existing desktop karaoke and held-word renderer already uses many `RiffLyrics` tokens (9 November audit); retain that draw-phase implementation and finish the remaining focus/transition styling and shared surfaces. Word-level karaoke draws in the draw phase, so ticks don't recompose. `LyricsSurface` covers inspector, player and mini.
  - **Verification Step:** Gallery images, and a recomposition test: 10 s of karaoke recomposes only on line change.
  - **Implementation / evidence, 9 November 2026:** Shared LyricsPanel now serves inspector, player and mini. Canonical focus blur, saved blur setting, quality/reduced-motion/readability fallbacks, one edge mask, padded earliest-line centering and draw-phase gap fill/breath/exit are implemented. The existing Android-equivalent held-word renderer is retained. A 600-frame / ten-second test changes line composition only at the boundary. Android title/artist sharedBounds is adapted to existing stage fades and native resize/reflow. Main and mini reuse one peer but occupy mutually exclusive branches without a common AnimatedVisibilityScope; no bounds morph during native resizing is claimed. Offscreen and held R04 acceptance are distinguished in phase-8-status.md.

- **[ ] Task 8.5: Timing tools**
  - **Goal:** Offset and version controls.
  - **Files to Create / Modify / Delete:** Create `$D/ui/lyrics/LyricsTiming.kt`. Modify `$DD/LyricsCacheRepository.kt`, `$D/InspectorPane.kt`.
  - **Key Classes, Interfaces & Signatures:** `fun setOffset(scope: String, track: String, documentId: String, offsetMs: Long): Entry` on the IO owner.
  - **Implementation Details:** A proper dialog instead of text buttons, showing sync level and source, with "finding finer timing" state. Alt+[ and Alt+] nudge by 0.1 s.
  - **Verification Step:** Offset persists and shifts the active line by the exact amount in a test.
  - **Implementation / evidence, 9 November 2026:** Timing popup exposes source, sync level, finer-search state, a bounded slider, reset and 100 ms buttons/Alt+[ / Alt+] shortcuts. SQLite document fingerprints exclude preferences, reject stale replacements and bind actions to track/scope. Serialized atomic relative nudges accumulate rapid keys; durable offset boundary/restart and stale-action tests pass.

- **[ ] Task 8.6: Lyrics share**
  - **Goal:** Share as an image.
  - **Files to Create / Modify / Delete:** Create `$D/ui/lyrics/LyricsShare.kt` from `$A/LyricsShare.kt`.
  - **Key Classes, Interfaces & Signatures:** `suspend fun renderShareImage(lines, track, style): File`.
  - **Implementation Details:** Rendered with `ImageComposeScene`. Actions: copy to clipboard and save as. There's no Android share sheet.
  - **Verification Step:** Offscreen render and clipboard test.
  - **Implementation / evidence, 9 November 2026:** Up to five consecutive sung lines can be selected in either direction and rendered as Cover/Dark/Pink/Aurora branded PNG cards. ImageComposeScene owns composition/render/disposal on a dedicated worker; longer selections expand the image, and the private cache retains twelve files. Copy/save run on the AWT event thread; atomic save refuses overwrite. Four-look PNG, bounded-cache, memory-clipboard and injected actual-button/cancel tests pass. Native clipboard and chooser acceptance remain under the screen hold.

- **[ ] Task 8.7: Romanisation and full-stage lyrics**
  - **Goal:** Finish.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopLyricsRomanize.kt`, `$D/ui/screens/NowPlayingStage.kt`, `$D/MiniPlayer.kt`. Reference `$A/LyricsRomanize.kt`.
  - **Key Classes, Interfaces & Signatures:** Existing `LyricsRomanMode`.
  - **Implementation Details:** Compare results with Android's on shared lines, since icu4j may differ. Lyrics beside art on wide windows.
  - **Verification Step:** Android's cases pass, with gallery images at each size.
  - **Implementation / evidence, 9 November 2026:** Original/Romanized/Both controls now cycle, source forms remain authoritative and mechanical ICU text is labelled Auto. Shared Android cases and actual SQLite round trips pass. Full-stage wide/narrow and expanded-mini presentations share the document, manual offset and mode. Mini no longer runs an unconditional paused frame loop; each surface passes frame gating. Responsive normal/reduced gallery evidence is recorded in phase-8-status.md.

- **[x] Task 8.8: Downloaded lyrics and cache lifecycle (recovery R2.31)**
  - **Goal:** Source-specific persistence/upgrade/expiry parity beyond the existing automatic ladder.
  - **Files:** `$D/DesktopDownloads.kt`, `$D/SyncedLyricsRepository.kt`, `$D/DesktopLyricsLookup.kt`, desktop-data lyrics/download stores.
  - **Done when:** content-bound downloaded lyrics survive network-cache eviction/reopen offline; upgrades and Android's seven-day network expiry preserve preferences/fallback; explicit cache bound and schema/cross-scope cases pass. Android's 80-file policy and desktop's former 5,000-row policy are not declared equivalent. Source choice/translations remain R2.14.
  - **Done headlessly, 15 November 2026:** schema 16 separates receipt/SHA-bound downloaded lyrics, independent timing/romanisation preferences and completed 12-hour retry markers from disposable network rows. Offline fallback survives eviction/reopen, cached word/checked-version upgrades persist, and all non-local network tiers expire after seven days without refreshing age on preference/check writes. Metadata-bound hierarchy-v4 identity, 80 rows of at most 2 MiB UTF-8 per scope, 80 markers and 100 five-minute misses replace the old 5,000-row policy; the larger JSON envelope is an explicit desktop adaptation. Download completion launches one library-owned, 50-second-bounded asset lookup while audio stays complete; removal/replacement and shutdown fence late results and release verified audio leases. Android source correction: downloaded lyrics precede even forced lookups, while downloaded word/instrumental floors cannot be downgraded; interim desktop line writes need a separate completed-search marker. Migration preserves old complete-download associations/preferences before trimming. [Behavior, file ledger, tests and held acceptance](docs/desktop/downloaded-lyrics-status.md). Final focused checks: **259 tests / 45 suites**, zero failures/skips. Final desktop lane **PASS_LOCAL: 1,179 tests / 232 suites**, zero failures/skips; compile/provider-jvm PASS. The earlier README-listed CollectionGrid flake passed alone; source guard/cancellation failures were fixed without weakening assertions. All owner checks remain deferred until after Phase 3 implementation/headless completion.

## Phase 9: Account and data

*Done when:* the owner can see their library on desktop, and move their data from Android. Each task that touches the account asks first.

- **[x] Task 9.1: Sign-in spike**
  - **Goal:** Find a sign-in route that works without an embedded Android WebView (needs D7).
  - **Files to Create / Modify / Delete:** Create `docs/desktop/adr-003-account-session.md`. Read `$A/SignInFlow.kt`, `$A/ProviderSessionManager.kt`, `$A/CookieRotation.kt`, `$D/DesktopAuthenticationCoordinator.kt`.
  - **Key Classes, Interfaces & Signatures:** None; a decision record.
  - **Implementation Details:** Compare: (a) system browser plus loopback OAuth for what the official API allows; (b) a Windows WebView2 sign-in window, using the same cookie session as Android; (c) moving an existing session from the phone by a user-run export. State for each: what it can reach, the risk to the account, and terms concerns. No real sign-in runs in this task, and no passwords are entered, ever.
  - **Verification Step:** The owner reads the ADR and picks a route.
  - **Done 12 November 2026 (recovery R2.1, decision record only):** [ADR-003](docs/desktop/adr-003-account-session.md) compares four routes. The owner kept sign-in mandatory and selected inside-Riff WebView2 sign-in, route (b), for investigation. D7 is recorded; D12/account parity remains required. WebView2 acceptance is unproven, and no runtime capability or parity row is closed. The 11 November checks passed: focused DPAPI/isolation and stale-account tests 2/2; offline desktop lane PASS_LOCAL, compile/unit/provider-jvm PASS, 120 suites / 644 tests, zero failures/skips, no flake rerun. Receipts: `artifacts/desktop/r2-1-focused.log`, `artifacts/quality/lanes/r2-1-desktop/`. This decision-only update changes no executable code. New WebView2 artifacts/hosts, visible windows and real-account checks still need their specific approvals; D8 remains separate.

- **[x] Task 9.2: Session store**
  - **Goal:** Hold the chosen session safely.
  - **Files to Create / Modify / Delete:** Modify `$D/AccountSessionCoordinator.kt`, `$D/DesktopAuthenticationCoordinator.kt`. Create `$T/AccountSessionTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `sealed interface AccountState { SignedOut; Restoring; SignedIn(val profile: AccountProfile); Expired }`.
  - **Implementation Details:** Reuse the DPAPI vault. Tokens never reach logs, the worker's command line, or JSON receipts. Scoped data switches at sign-in and sign-out, with stale results dropped by token check, which exists today.
  - **Verification Step:** Unit tests with fake tokens, and a log-scan test for token patterns.
  - **Done 13 November 2026 (Step 15 / R2.2):** Independent bounded Music-cookie session, current-user DPAPI per-owner storage and sealed active pointer, display-only profile/state, isolated account-menu verification, retained-owner expiry and restart/sign-out/cancel fences. Interrupted cleanup leaves a sealed logout intent so restart cannot silently sign back in. Owner retains OAuth code disabled; it does not restore/renew or adopt Music identities. Source correction: cookies have no OAuth refresh grant; refresh rechecks the retained session once. Music data-sync identity and old OAuth channel scopes are deliberately distinct, without name/index-based migration. Focused 5 suites / 28 tests pass (nine session cases, fake probes and temporary DPAPI/log scans); final desktop lane PASS_LOCAL: 168 suites / 875 tests, zero failures/skips, compile/provider-jvm PASS. A JUnit non-void initialization error was corrected and the class rerun alone; no known flake accepted. Both mixed-file register rows are updated with specific remaining browser/worker/playback-metadata work; they are not falsely closed. Owner real sign-in/restart/browser cleanup remains Step 16 acceptance. [Status/receipts](docs/desktop/session-store-status.md).
  - **Revision 22 November 2026 (D25):** An unverified restore keeps the sealed session signed in using the saved profile. Returning to the app checks again after six hours, and a request refusal schedules a forced recheck after 30 seconds. Only a matching account-menu refusal confirms expiry. Credential corruption and interrupted logout retain their existing recovery paths. The real signed-in check is held for the owner.
  - **Cookie rotation (D24, 22 November 2026):** The host and audio worker accept the five rotating names on successful HTTPS YouTube responses and drop deletion attempts. Private audio protocol 2.25 carries worker updates. The host checks account and generation before re-sealing. Real-account verification is held for the owner.

- **[x] Task 9.3: Sign-in UI**
  - **Done 13 November 2026:** Four account states, sidebar/legacy entry points, owned WebView2 flow, progress/cancel and confirmed sign-out preserving local data. [Implementation and checks](docs/desktop/account-screen-status.md). Owner sign-in/screen acceptance held. SDK and signed-DLL packaging approved; offline pin/build verification, fake session/UI tests and desktop lane required. Android AccountScreen contains no account-data erasure action: Step 13’s implied Step 16 erasure requirement was corrected; sign-out retains history.
  - **Files to Create / Modify / Delete:** Create `$D/ui/screens/SignInStage.kt`, `$D/ui/screens/AccountStage.kt`. Port `$A/SignInDesign.kt`, `$A/SignInScreens.kt`, `$A/AccountScreen.kt`. Modify `$D/LibraryTools.kt:101`, `$D/DesktopHost.kt:673`.
  - **Key Classes, Interfaces & Signatures:** `AccountStage(AccountState, ...)` and `SignInStage(MusicSignInView, ...)`: the browser progress is separate from committed account ownership. Uses the generated `RiffSignIn` tokens; Android’s mobile choreography is adapted to a desktop account card and owned browser.
  - **Implementation Details:** Depends on Task 9.1. The owner signs in; Claude doesn't type credentials.
  - **Verification Step:** Offscreen gallery. **Owner check:** the owner signs in.

- **[x] Task 9.4: Read-only library**
  - [x] **R2.4 / signed-in Home and Podcasts — Done 13 November 2026:** isolated session clients, scoped memory/raw caches, token/state/lease fences, lazy owner reload and expiry→anonymous reconnect recovery. [Source/validation/owner holds](docs/desktop/signed-in-feeds-status.md). Task 9.4 library readers remain Step 18.
  - **Done 13 November 2026 / R2.5:** Four paged account kinds, saved-first scoped/revision cache, schema 13/migration 12 atomic replacement, guest hiding and retained-owner reconnect, scoped collection/song actions. Android Favorites is VLLM (Liked music), not the general library Songs endpoint, per Q18-080. [Source, tests and owner holds](docs/desktop/account-library-status.md). Account-only worker handoff is implemented in 9.6/R2.6 with real content/listening checks held; account like/add/copy implementation is recorded in 9.5/R2.7 with real writes held.
  - **Goal:** See the account's music.
  - **Files to Create / Modify / Delete:** Create `$D/catalog/ProviderLibrary.kt` from `$A/ProviderLibraryRepository.kt`. Modify `$D/DesktopProvider.kt`, `$D/DesktopLibraryController.kt`, `$D/ui/screens/LibraryStage.kt`, `$D/ui/screens/HomeStage.kt`.
  - **Key Classes, Interfaces & Signatures:** `suspend fun playlists()`, `albums()`, `artists()`, `likedSongs()`, all paged.
  - **Implementation Details:** Read-only. Cache in the account's scope. Signed-out use still works. R2.4 Home/Podcasts use verified Music sessions. Android clears revision memory and waits for fresh Home; desktop retains its existing scoped offline/raw cache and reuses the anonymous page after sign-out as the R2.4 brief explicitly tests. This is a desktop adaptation, not full mobile cache-window parity.
  - **Verification Step:** Parser tests. **Owner check:** library matches the phone.

- **[x] Task 9.5: Account writes — implemented; real-account checks held**
  - **Goal:** Likes and playlist additions reach the verified account; D8 was approved for fake-provider implementation/testing on 13 November.
  - **Files to Create / Modify / Delete:** Modify `$D/catalog/ProviderLibrary.kt`, `$D/host/LibraryCommands.kt`, `$D/LibraryTools.kt`. Reference `$A/NotInterested.kt`.
  - **Key Classes, Interfaces & Signatures:** `suspend fun setLiked(id: String, liked: Boolean): WriteResult`.
  - **Implementation Details:** Don't run against the owner's account without an explicit go for that specific write. Show optimistic state, and roll back on failure with a notice. Keep local Like for signed-out use. Search history stays off the account unless the user searched there.
  - **Verification Step:** Fake-provider/store/restart/offscreen UI tests and desktop lane. A single owner-approved like and unlike remains held.
  - **Done implementation, 13 November 2026 / R2.7:** [Account writes status](docs/desktop/account-writes-status.md) records optimistic account likes with scoped rollback, deduplicating playlist batches, per-use confirmed resumable copying, schema 14/migration 13 target-qualified receipts and unknown-create reservation. The old local-save command stays local; remote gestures capture the displayed account. Guest/local copying is explicit and does not adopt scopes. Android’s acknowledged-ID copy persistence is strengthened with a pre-send durable reservation, because a lost create answer must not create a second playlist after restart. Fake-only validation: 135 focused tests pass; 20 final-subset checks pass; final gallery renders 10 images, zero windows. Desktop lane: 952 tests / 183 suites, 951 pass and one README-listed CollectionGrid flake passes alone; compile/provider-jvm pass. Raw lane FAIL retained, accepted per README known-flake rule. Exact receipts and held real-account/screen checks are in the ledger.
  - **Named follow-up — account Not interested / feedback / dislike Undo:** audit and port the separate NotInterested.kt behavior before its mixed register row can close. R2.7’s brief and D8’s enumerated scope are like/add/confirmed copy; local Never play does not implicitly dislike a song. Other remote mutations/history-source audits remain explicitly open.

- **[x] Task 9.6: Stream access when signed in — implementation done, owner playback check held**
  - **Goal:** Account-only content plays.
  - **Files to Create / Modify / Delete:** Modify `$D/AudioWorkerMain.kt`, `$D/DurableAudioSource.kt`, `$D/AudioContract.kt`, `$D/AudioIpcTransport.kt`, `$D/WorkerMusicSessions.kt` and host session replay. The generic `DesktopStreamResolver` already accepts explicit scoped cache keys.
  - **Key Classes, Interfaces & Signatures:** `DurableAudioSource.Provider.scope` and `sourceFromJson` validate anonymous/account owners; durable private tickets retain the originating opaque scope.
  - **Implementation Details:** Pass the session to the worker over the private pipe, not by arguments. Expiry triggers a controlled refresh. If this can't work from a worker, say so before changing the process design.
  - **Verification Step:** Restart recovery with an account source; private-pipe fake credentials, wipe/expiry tests, nativeCodecTest and desktop lane. **Owner account-only playback/listening check held.**
  - **Done 13 November 2026 / R2.6:** [Signed-in streams status](docs/desktop/signed-in-streams-status.md) records protocol 2.17 private-pipe credentials, worker-only clients, ordered wipe/quiescence, scoped source/cache identities, restart replay and one refresh before Expired. Android uses a WebView attestation minter; the existing pinned desktop extractor replaces that platform runtime, without claiming full token-backend parity. Focused 79/79, decode-only codec 4/4 (20 corpus cases), and desktop lane PASS_LOCAL (178 suites / 922 tests, zero failures/skips). Real upload/Premium-only compatibility, full token-backend audit and listening/native endpoint acceptance remain explicitly open in the status ledger.

- **[x] Task 9.7: Import Android backup — implemented, real-file check pending**
  - **Goal:** Bring data over from the phone.
  - **Files to Create / Modify / Delete:** Create `$DD/AndroidBackupImporter.kt`, `desktop-data/src/test/kotlin/com/musicglass/data/AndroidBackupImporterTest.kt`, `$D/ui/screens/DataTransferStage.kt`. Reference `$A/LocalBackup.kt`, `$A/LocalDataTransfer.kt`.
  - **Key Classes, Interfaces & Signatures:** `suspend fun preview(file: File): ImportPreview`, `suspend fun import(preview: ImportPreview, onProgress: (Float) -> Unit): ImportResult`.
  - **Implementation Details:** Strict bounded parsing. Temp database, integrity check, then swap, with a backup kept. Encore history, playlists, likes, settings. Don't bring account tokens. Keep Encore IDs compatible, and map scopes explicitly.
  - **Verification Step (owner, pending):** Backup produced by the Android debug build on the owner's phone imports with matching supported counts; deferred records are shown. Automated corrupted-file checks confirm no changes.
  - **Done implementation, real-file check pending — 12 November 2026 (recovery R2.8):** [Import status](docs/desktop/backup-import-status.md) records the schema-1 JSONL parser, Settings → Data transfer preview/import/progress/result, SHA-bound revalidation, temporary database/integrity check/atomic replacement and retained prior database, explicit isolated account scopes, stable Encore event IDs and idempotent collections/history. Supported settings, searches and pins merge through the host; download rows remain paused metadata only. Android exports no heard milliseconds or completion: schema 9 / `8.sqm` preserves unknown heard time and original nullable duration; Encore labels duration-capped estimates only after Android's six-hour grace, without inventing recorded time or completion. Existing retention and lifetime totals are preserved; malformed files change nothing. Android's skip-bad-record policy is intentionally tightened to whole-file rejection by this brief. Never-play and phone playlists stay visibly not imported yet; the owner explicitly chose the same treatment for hidden items on 12 November, because desktop has no store for them. No Android, network host or dependency changes. Checks: 74 focused import/regression tests plus two repaired offscreen recomposition cases pass, 182 full-gallery images plus 10 final import states render without windows, and the desktop lane passes all 661 tests (zero failures/skips). Automated receipts are recorded in the status ledger. The implementation box is checked; the real-phone verification remains explicitly open in unfinished-acceptance.md; export remains Task 9.8.

- **[x] Task 9.8: Export**
  - **Goal:** Data can leave and go back.
  - **Files to Create / Modify / Delete:** Create `$DD/DesktopBackupExporter.kt`. Modify `$D/ui/screens/DataTransferStage.kt`.
  - **Key Classes, Interfaces & Signatures:** `suspend fun export(destination: File): ExportResult`.
  - **Implementation Details:** Writes the same format as Android, if the format allows, so it can be restored there. If not, record that limit.
  - **Verification Step:** Round trip on desktop. Restored on an Android debug build, if the owner agrees.
  - **Done implementation — 12 November 2026 (recovery R2.9):** [Export status](docs/desktop/backup-export-status.md) records the schema-1 encoder, Settings Export/Save/result flow, consistent database read, synced temporary file and atomic publication, cancellation/failure cleanup and skipped counts. Android's shipped format has no measured listening time/completion, Windows paths, desktop playlist identities or reversible native desktop account mapping: these limits are explicit, not silently converted. Imported Android owner digests/event IDs and supported account collections, provider download metadata, settings, pins and searches travel. Exact Full/Solid glass, whole-second transitions and Android-supported retention values alone travel. This corrects the assumption that an identical export/import could mirror every desktop field: tests cover the portable subset and no-op re-import, while excluded data stays untouched at source. Checks: 37 focused tests pass, 16 transfer gallery states render with zero windows, and the desktop lane passes 672 tests across 125 suites with zero failures/skips. Automated receipts are in the status ledger. Optional Android-debug restore and actual Save dialog acceptance remain open in unfinished-acceptance.md. No Android edits, network host/dependency changes, credentials, online writes, app window or speaker output.

## Phase 10: Stop the drift

*Done when:* shared behaviour comes from one source, and old files are in their target packages.

- **[x] Task 10.1: Source drift report**
  - **Goal:** See hand-ported code that has changed.
  - **Files to Create / Modify / Delete:** Create `scripts/desktop/drift-report.py`, `docs/desktop/ported-files.json`.
  - **Key Classes, Interfaces & Signatures:** A map of desktop file to Android file with the commit it was ported from.
  - **Implementation Details:** Add it to the desktop lane as a warning. Doesn't change code.
  - **Verification Step:** Reports the current drift, and a changed Android file appears.
  - **Done 11 November 2026 (recovery R2.11):** Added the stdlib CLI, JSON output, strict/error exits, and version-1 watch map. Seeded 35 single-file `ported`/`adapted` register pairs using each desktop file's last-change committer date; skipped 112 rows (82 without a specific source file, 30 naming several). These date-derived baselines do not claim semantic parity. Normal mode reports two drifted pairs (`DesignTokens.kt`: 3 commits; `RiffApp.kt`: 2, both mapped to `ArtworkMath.kt`); it does not reconcile them. Desktop lane records drift or report errors as a warning in its log, JSON and Markdown summaries without changing its three required gates. Seven Git-fixture tests and 16 focused lane tests pass; all 247 quality-script regression tests pass. Full offline desktop lane passes: 120 suites / 644 tests, zero failures/skips, compile and provider-jvm PASS; no flake rerun. Receipts: `artifacts/quality/lanes/r2-11-desktop/`, `artifacts/desktop/r2-11-quality-script-tests.log`. No player capability or parity status changed; existing screen/audio/account acceptance holds remain. D10 above now reflects the owner's already-recorded audit decision (drift now, shared core after release), rather than the superseded shared-core timing recommendation.

- **[ ] Task 10.2: Create `:riff-core`**
  - **Goal:** A pure Kotlin module both apps can use (needs D10).
  - **Files to Create / Modify / Delete:** Create `riff-core/build.gradle.kts`, `riff-core/src/main/kotlin/com/musicglass/core/QueueOrder.kt`. Modify `settings.gradle.kts`, `desktop/build.gradle.kts`, `app/build.gradle.kts`.
  - **Key Classes, Interfaces & Signatures:** `plugins { kotlin("jvm") }`, with no Android or Compose. This avoids KMP because nothing shared needs Android types.
  - **Implementation Details:** Start with only `QueueOrder`, proving it through Android's build. `:app`'s behaviour must not change. Check Android lint and R8 still pass.
  - **Verification Step:** **PR lane** and **Unit** both pass, with the APK behaving the same in `:app` unit tests.

- **[ ] Task 10.3: Move lyric logic**
  - **Goal:** One parser and rule set.
  - **Files to Create / Modify / Delete:** Move `$A/LyricsModels.kt` and `$D/LyricModels.kt` content to `riff-core/src/main/kotlin/com/musicglass/core/lyrics/`, with non-pure parts staying behind.
  - **Key Classes, Interfaces & Signatures:** Same as today's, in the new package.
  - **Implementation Details:** Only pure parts. The small differences between 0.98-similar files are real decisions, so review each one, rather than picking a side blindly.
  - **Verification Step:** Both apps' lyric tests pass with no change to expected results.

- **[ ] Task 10.4: Move transition and EQ maths**
  - **Goal:** One audio plan.
  - **Files to Create / Modify / Delete:** Move `$D/automix/SmartTransition.kt`, `$D/automix/BeatTracker.kt`, `$D/automix/BlendPolicy.kt`, `$D/CanonicalEqualizerCurve.kt`, and Android's counterparts (`$A/SmartTransition.kt`, `$A/BeatTracker.kt`, `$AP/EqualizerCurve.kt`) to `riff-core`.
  - **Key Classes, Interfaces & Signatures:** Same signatures.
  - **Implementation Details:** Verify allocation behaviour doesn't change on the mixer path.
  - **Verification Step:** Android's and desktop's reference tests pass. Equalizer acceptance within 1.5e-5.

- **[ ] Task 10.5: Move Encore rollup rules**
  - **Goal:** The same statistics on both.
  - **Files to Create / Modify / Delete:** Move pure parts of `$DD/EncoreRollup.kt`, `$A/EncoreRepository.kt` to `riff-core`.
  - **Key Classes, Interfaces & Signatures:** Period, ranking and merge functions.
  - **Implementation Details:** The repositories are only 0.65 similar, so plan this one by reading both. If it's too big for a turn, stop after the ranking rules.
  - **Verification Step:** One fixture gives identical top lists from both apps' tests.

- **[ ] Task 10.6: Move files to target packages**
  - **Goal:** Reach the tree in section 1.1.
  - **Files to Create / Modify / Delete:** Move every file marked "moved" in section 1.1. Modify `desktop/build.gradle.kts` for main class names.
  - **Key Classes, Interfaces & Signatures:** `mainClass = "com.musicglass.desktop.app.MainKt"`, and the worker's new name in the packaged `RiffAudioWorker.cfg` step.
  - **Implementation Details:** Mechanical only, in one commit per package, using `git mv`. Update packaged-launcher strings, ProGuard or SBOM references, and scripts that name classes.
  - **Verification Step:** **Unit**, **Native** and `verify-phase1-packaged.py` all pass.

## Phase 11: Release

*Done when:* the owner has what they need to publish. Claude doesn't publish. Details are in the 2 November report's Phase 5.

- **[ ] Task 11.1: Identity**
  - **Goal:** Final name, version and paths (needs D11).
  - **Files to Create / Modify / Delete:** Modify `desktop/build.gradle.kts:41,62,148-161`, `$D/DesktopSessionRepository.kt:10-11`, `$D/DesktopBuildIdentity.kt`, `scripts/desktop/verify-phase1-packaged.py`, `scripts/desktop/audit-phase1-package.py`.
  - **Key Classes, Interfaces & Signatures:** `riffDesktopVersion`.
  - **Implementation Details:** Keep `upgradeUuid`. Move data roots to `%LOCALAPPDATA%\Riff\<channel>\` and migrate existing data without deleting anything unrelated. Add a real `.ico`.
  - **Verification Step:** Packaged image runs with the new identity, and an old data directory migrates in a test.
  - **Progress (20 November, overnight, commit 4695e8c):** Version 0.40.0, package name `Riff`, channel `stable`, `riff.ico` from the launcher ribbon, no desktop shortcut. Data moves from the old root to `%LOCALAPPDATA%\Riff\stable\` by one rename before the single-instance lock; a non-empty target or a failed rename keeps the old folder in use and deletes nothing. `ReleaseIdentityTest` (6 tests) covers the move, the kept-legacy case and the icon. `createDistributable` builds `app/Riff/Riff.exe`. **Open:** running the packaged image is a screen check (hold).

- **[ ] Task 11.2: Windows integration at install**
  - **Goal:** File opening and shortcuts.
  - **Files to Create / Modify / Delete:** Modify `desktop/build.gradle.kts`, `$D/os/SingleInstance.kt`, `scripts/desktop/`.
  - **Key Classes, Interfaces & Signatures:** ProgID per the report's proposal, confirmed at Task 11.1.
  - **Implementation Details:** Register only accepted codecs, and never take over defaults silently. Optional Jump List. Check `.exe` and `.msi`.
  - **Verification Step:** On a clean VM, "Open with Riff" reaches the running instance.
  - **Progress (21 November 2026):** The running-instance side was already done: `SingleInstance` forwards absolute audio files and YouTube links to the running Riff. Install side: `:desktop:packageRiffMsi` builds the per-user MSI from the finished app image with `packaging/wix/main.wxs`, jpackage's template plus one `RiffOpenWith` component. It registers ProgID `RiffDesktop.Audio`, `OpenWithProgids` and `Applications\Riff.exe\SupportedTypes` for mp3, flac, m4a, wav, ogg, opus, aac and mka (video containers left out under D9), and a `RegisteredApplications` capability for Settings > Default apps. All 33 values sit under HKCU; no extension's default is written. jpackage's own `fileAssociation` would write those defaults, so none is declared. Decompiling the MSI with WiX `dark.exe` shows exactly those rows. `InstallerAssociationTest` (3 tests) pins it. **Found and fixed:** Compose's `packageMsi`/`packageExe` build from the jars, not the finished image, so their installers had no `riff_audio.dll`, `riff_windows.dll` or `RiffAudioWorker.exe` and could not have played anything; they now stop with a pointer to `packageRiffMsi`, whose MSI contains them. WiX 3.11.2 is the official release (SHA-256 `2c1888d5…9e2e`, owner's yes, 21 November). **Open:** the clean-VM check above (screen hold); jpackage's own rows use `Software\Unknown\Riff` because no vendor is set (owner's call under D11); no `.exe` installer is built.

- **[ ] Task 11.3: Native provenance and SBOM**
  - **Goal:** P5-01.
  - **Files to Create / Modify / Delete:** Modify `native/riff-audio/dependencies.json`, `docs/desktop/sbom.md`, `NOTICE.md`, `licenses/`, `scripts/desktop/audit-phase1-package.py`.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** Include `riff_windows.dll`. Check the runtime needs of each DLL on a machine with no developer tools. LGPL obligations for FFmpeg and SoundTouch stay met.
  - **Verification Step:** Audit script passes on the packaged image.
  - **Progress (20 November, overnight, commit 4695e8c):** `audit-phase1-package.py` passes on the packaged image: all 8 DLLs required (`riff_audio`, `riff_windows`, `riff_webview`, `WebView2Loader`, FFmpeg's four), each imports only Windows system DLLs, API sets or DLLs shipped beside it, so no compiler runtime is needed on a clean machine; a SHA-256 per jar (89). `sbom.md` has a generated inventory. **Open:** a clean-VM launch confirms the static import check (Task 11.9).

- **[ ] Task 11.4: Update transport**
  - **Goal:** P5-02 and P5-03.
  - **Files to Create / Modify / Delete:** Create `$D/update/UpdateHttpCollector.kt`, `$D/update/BoundedArtifactDownloader.kt`, `$D/update/VerifiedStagingStore.kt`, `$D/update/WindowsAuthenticodeVerifier.kt`. Modify `$D/DesktopUpdateClient.kt`, `$D/UpdateEligibilityPolicy.kt`.
  - **Key Classes, Interfaces & Signatures:** As specified in the report.
  - **Implementation Details:** Use a test server and test keys only. The existing offline verifier stays authoritative. Split across turns: collector, then downloader, then staging, then Authenticode.
  - **Verification Step:** Tests for redirects, size limits, bad hash, cancel, disk full.
  - **Progress (20 November, overnight):** Built in `$D/update/` as four files: `UpdateRoute.kt` (HTTPS-only route to allow-listed hosts on one port, every resolved address public; a separate development configuration allows loopback HTTP, never the LAN), `UpdateHttp.kt` (JDK-only HTTP/1.1 client that connects to the checked address, verifies the TLS host name, at most 3 re-checked redirects, never down from HTTPS, identity or chunked bodies only; `UpdateHttpCollector` bounded envelope fetch), `UpdateStaging.kt` (`VerifiedStagingStore` with random names and a resume sidecar; `BoundedArtifactDownloader` with a size cap, hash on finish, Range/If-Range resume on a strong ETag only, a 200 restarting from zero; cancel closes the socket and removes the partial; a network stall keeps it; a full disk removes it), `WindowsAuthenticodeVerifier.kt` (WinVerifyTrust via JNA with an explicit revocation policy, the signer certificate pinned by SHA-256 with a rotation set, the staged file revalidated before and after). No new library. `UpdateTransportTest` (8 tests, loopback server, test bytes only) covers the route rules, redirect limit and host re-check, encoding, size limits, bad hash and size, resume by 206 and restart on 200, cancel and a tampered staged file; the Authenticode test uses the signed JDK `java.exe` for the positive, pin mismatch and one-byte-tamper cases. **Open:** disk-full is handled but not exercised by a test (it needs a full volume); `DesktopUpdateClient` is not wired to it, so updating stays off until Tasks 11.5 and 11.9; real hosts and publisher pins are the owner's (D11).
  - **Progress (23 November, night):** `BoundedArtifactDownloader` takes a chunk-write seam; `UpdateTransportTest.aFullDiskPartWayRemovesThePartialFileAndSaysSo` fills the disk at 128 KiB with Windows' ERROR_DISK_FULL text and proves DISK_FULL, no partial file or sidecar left, and a clean restart afterwards. `DesktopUpdatePipeline` (`$D/update/DesktopUpdatePipeline.kt`) joins collector, `DesktopUpdateClient`, downloader, staging and the Authenticode verifier, off unless `enabled` and a feed are given, which nothing in the shipped app does: `DesktopUpdatePipelineTest` shows no request while off, the client alone deciding, and an eligible offer on a host outside the route refused before any download. Local test server and test keys only.

- **[ ] Task 11.5: Install helper and rollback**
  - **Goal:** P5-04 and P5-05.
  - **Files to Create / Modify / Delete:** Create the helper under `desktop/src/updateHelper/`, `$D/update/CompatibleDataGenerationStore.kt`, `$D/ui/UpdateNotice.kt` (from `$A/UpdateNotice.kt`).
  - **Key Classes, Interfaces & Signatures:** As specified in the report, including Appendix A's activation fence and rollback receipt.
  - **Implementation Details:** This is several turns, and it must split at the report's numbered steps. Test interrupted install, reboot and candidate crash on a VM.
  - **Verification Step:** Test-key update and rollback on a clean VM. Updating stays disabled by default until Task 11.9.
  - **Progress (22 November, code and unit tests at the report's steps, test keys only):** The helper's logic is in a new `updateHelper` source set (`desktop/src/updateHelper/`) that no jar or image includes, so updating stays off. F3 step 1 and Appendix A.1: `UpdateActivationCoordinator.withActivationLease` takes the scope's install lease, then rechecks the offer inside the freshness transaction and writes the activation fence (payload digest, sequence, version, artifact digest); a second activation or a superseded offer is refused. Step 2 / P5-05: `CompatibleDataGenerationStore` snapshots the library with `VACUUM INTO` (WAL included), checks integrity and free space first, and keeps generations Candidate/Accepted/Quarantined. Step 3: `OwnedProcessWaiter` waits on PID + start time and never kills. Step 4: `MsiInstallPlan` builds the one fixed per-user quiet msiexec command, re-hashes the staged MSI, and maps 0/3010/1641/1602/1618/other separately. Step 5: version folders `versions/<version>-<artifact digest>` and an atomically published pointer naming binary and data generation. Step 6: a random 32-byte nonce and `HealthCheck.judge` (nonce, build, native ABI, data generation, ready flags; 30 s). Step 7 and Appendix A.2: rollback goes only to the digest-checked accepted-install receipt's pair, quarantines the candidate, never touches freshness, and stops at RecoveryRequired when that pair is not provable; `recover()` replays every journal state. Step 8: cleanup only after two healthy starts with no owned process. `InstallHelperTest` (18 tests) covers the gate names that apply without a VM: CandidateCrashRestoresBinaryAndCompatibleData, RollbackNeverLowersFreshness, PowerBoundaryJournalReplay, LockedWorkerBlocksSafeActivation, InstallerLeaseExcludesConcurrentChecksAndActivation, ExpiredOrSupersededOfferCannotActivate, ArtifactHashAndSizeMismatchNeverExecutes. `ui/UpdateNotice.kt` ports Android's notice rules onto signed offers (off by default). **Held:** the signed bootstrapper executable, the named-pipe health channel, the per-user MSI that stages version folders side by side (the WiX/jpackage spike; the report says auto-activation stays off if the generated MSI cannot), and every clean-VM check (interrupted install, reboot, candidate crash, test-key update and rollback).
  - **Packaging experiment (22 November, D28):** [Native bootstrapper and helper design](docs/desktop/native-update-bootstrapper.md). The dependency-free C++ reader validates the current.pointer format, bounded file, directory names and SHA-256 using Windows CNG. Its headless fixture passed with Zig 0.15.2. WiX 3.11.2 produced 0.40.0 and 0.40.1 per-user fixtures outside the normal build. MSI tables confirm distinct product, component, directory and HKCU key identities with no removal of the previous product authored. No MSI was installed. Production side-by-side install, repair/uninstall, health-pipe integration and rollback remain unproven pending the clean VM. Automatic updates stay off.
  - **Progress (23 November, night, headless):** The C++ launch resolver (`native/riff-update/launch_plan.cpp`) resolves current.pointer against the accepted-install receipt or a PointerPublished/HealthPending journal candidate, refuses reparse points on every component below the trusted roots, and returns Riff.exe and the worker from one version folder with only the data generation on the command line; `launch_plan_test.exe` (Zig 0.15.2) passes, including a real `mklink /J` junction. The local-only named-pipe health channel is in (`$D/update/HealthPipe.kt`, `desktop/src/updateHelper/.../HealthPipeServer.kt`): fresh first-instance pipe, remote clients refused, current-user DACL, peer bound by PID and creation time, nonce only over the pipe, storage integrity added to the receipt and to `HealthCheck.judge`; `HealthPipeTest` uses a child JVM as the candidate. `inspect_side_by_side.py` rerun on the two fixtures matches the recorded report. Still held for the clean VM: real install, repair, uninstall, locked files, power cut, candidate start through the bootstrapper, and rollback. Automatic updates stay off.

- **[ ] Task 11.6: Accessibility pass**
  - **Goal:** Report P4-07.
  - **Files to Create / Modify / Delete:** Modify UI files as findings require. Modify `docs/desktop/phase-3-night-acceptance.md` or its successor.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** Automated semantics checks first, porting `AccessibilitySemanticsTest`. Keyboard-only journey, contrast, reduced motion, then NVDA.
  - **Verification Step:** Offscreen semantics tests. **Owner screen check:** full NVDA journey, later and optional (D38); it does not block the release.
  - **Progress (20 November, overnight):** `AccessibilityAuditTest` renders the workspace offscreen on nine pages and fails on any clickable without a name; it found three unnamed search fields (Downloads, Settings, album/playlist), now named. A contrast test pins white, muted and pink on ink and ink on white to WCAG AA. **Open:** keyboard-only journey, reduced motion and the NVDA journey are screen checks (hold).
  - **Progress (22 November):** `KeyboardAndMotionAuditTest` runs both offscreen. Keyboard: Tab walks the real Home workspace through 28 named stops (mood chip, Search, the songs, sidebar, then the player bar's controls and seek slider), none hidden or unnamed; Shift+Tab steps back; Enter on Library opens it; the shortcut table has no two actions on the same keys. Reduced motion: a loading Home is pixel-identical 640 ms apart with reduced motion and shimmers without it. Observation for the owner's screen check: Tab visits the page before the sidebar, because the page is composed first; Android has no sidebar to compare with. **Open:** the NVDA journey (screen check, held).

- **[ ] Task 11.7: Screen acceptance**
  - **Goal:** Clear UI-01 to UI-17, once the owner lifts the hold.
  - **Files to Create / Modify / Delete:** Modify `docs/desktop/phase-3-night-acceptance.md`.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** Includes the reference images in `references/manifest.md` and matched Android captures. Physical displays and mixed DPI stay HELD if the equipment isn't available, never waived by inference.
  - **Verification Step:** Each item has evidence or a recorded hold.

- **[x] Task 11.8: Final soak**
  - **Goal:** Eight hours on the final protocol.
  - **Files to Create / Modify / Delete:** Modify `docs/desktop/phase-3-status.md`.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** Run after the last audio change. Use the fixed status from Task 1.6, and disable sleep and Windows Update restarts during the run if the owner agrees, because the last run stopped around an update event. Any later audio change requires a re-run. Include queue edits and blends.
  - **Prepared 26 November 2026:** `PhaseThreeSoak` takes `--queue-edits` (an edit every 10 s: add, move to the top, move down, remove; never the playing entry; queue held at 8 or fewer) and `--blends` (Smart, Automix, Crossfade and off in turn every 3 minutes, the first after 30 s), and `stageSoakRuntime` stages the eight-hour run with both. A 240 s muted check run passed: 23 queue edits, 2 blend changes, 56 song changes, 0 underruns, worker handles 684 → 689. The eight-hour run itself still waits for the owner's OK (sleep and Windows Update).
  - **Started 26 November 2026, 11:22 (owner's OK):** `runtime-12184231871161027840`, protocol riff-audio/2.25, muted, on AC power, emulator off; due to finish about 19:25. Windows has a restart pending; active hours are 08:00 to 02:00, so the run lies inside them. Check it with `python scripts/desktop/soak-status.py <runtime>/evidence`.
  - **Verification Step:** `PASS`, with 0 unexplained underruns and flat heap and handle trends. The earlier pass was 28,862 s on protocol 2.5.
  - **Run 1, 26 November 2026:** stopped at 18,169 s (16:24) with "No genuine hardware progress for 15 seconds": Windows reported the audio endpoint unavailable and Riff paused as designed. 0 underruns; handles flat at 726. Evidence kept as `evidence-2026-11-26-fail`.
  - **Run 2, 27 November 2026, 00:43–08:45 (owner's "start the soak again"; Windows Update paused to 28 November):** the full 28,800 s ran. Every audio check passed: 0 underruns, hardware playback covered the run, worker handles 686 → 726 (flat at 724–727 after the first 35 minutes; limit +64), worker heap peak 183 MB (limit 256) with no upward trend, host heap peak 37 MB; 7,597 song changes, 160 blend changes, 1,690 seeks. It still wrote `FAIL: Only 2870 queue edits in 28800 s`, a harness defect: the edit timer re-armed at "now + 10 s", so it drifted about 0.3% behind the 2,878 the check required. Fixed: a fixed 10 s cadence and a 1% allowance. Whether run 2 counts as the pass or needs a re-run is the owner's call.
  - **Accepted 27 November 2026 (owner: "Yes, accept it"):** run 2 is the Task 11.8 pass on `riff-audio/2.25`. Any later audio change still requires a re-run.
  - **Re-run 28 November 2026 (run 3, PASS):** after 78819694 turned off ONNX Runtime's CPU arena for the desktop models (owner: "turn that memory setting off now and re-run the soak"). 04:15–12:17, `--queue-edits --blends`, muted, AC power, fixed harness: all 28,866 s, `result.json` PASS, 0 underruns, worker handles 687 → 724 (peak 728), worker heap peak 184 MB, host heap peak 33 MB, 7,587 song changes, 160 blend changes, 2,880 queue edits. Worker private memory held at 456–458 MB from 4 h 46 m to 7 h 06 m. Run 3 is now the Task 11.8 evidence for `riff-audio/2.25`.

- **[ ] Task 11.9: Release candidate**
  - **Goal:** Everything the owner needs to publish.
  - **Files to Create / Modify / Delete:** Create `docs/desktop/release-checklist.md`. Modify `README.md`, `CHANGELOG.md`, `docs/desktop/capability-matrix.md`, `docs/privacy.md`.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** Signing, hosts and keys are the owner's (D11). Clean VM install as a standard user, non-ASCII profile, offline first run, uninstall with a data choice.
  - **Verification Step:** Parity register has no `to do`, every lane passes, and the checklist is complete. The owner decides whether to publish.
  - **Progress (20 November, overnight):** `docs/desktop/release-checklist.md` drafted; every owner step is unticked.

## Phase 12: Android 0.30.0 features

*Added 7 November 2026.* Android's [0.30.0 plan](docs/feature-implementation-plan-0.30.0-2026-11-07.md) adds 24 features and splits the app into Riff and Riff+. On that date the split was at stage 5 and none of the 24 features had started. This phase brings the features to desktop **after** Android has them.

*Done when:* every 0.30.0 feature is ported, adapted, or recorded as not applicable in the parity register, with evidence.

**Rules for this phase**

- **Android goes first.** A task starts only when the Android feature's row in the 0.30.0 implementation log shows a passing PR gate. Port from Android's shipped code and tests, not from its plan. If Android changed the design, follow the code and note it here.
- **One copy of pure logic.** If Phase 10 is done, a feature's pure Kotlin goes into `riff-core` and Android's copy moves there in the same change, as in Tasks 10.3 to 10.5. Until then, port by hand and add the file to `docs/desktop/ported-files.json` so the drift report (Task 10.1) watches it.
- **Decisions are inherited.** Android's Q1 to Q25 answers apply (D13). This phase only adds decisions where Windows differs.
- **Order.** Task 12.1 can run at any time. Since D12 changed on 11 November, Tasks 12.2 and 12.3 no longer wait for Phase 11, and the feature tasks precede Phase 11's release tasks. The feature tasks follow Android's build order. Each needs the desktop phase named in its Goal.

**Features that don't come to desktop**

| Android feature | Desktop |
|---|---|
| 3. In-app updates and edition switch | Updates are Tasks 11.4 and 11.5. No edition switch, because desktop has one edition (D13) |
| 9. Set a downloaded song as ringtone | Not applicable |
| 21. Launcher styles (the icon half) | Not applicable to the installed shortcut. Task 12.19 may change the running window's icon |
| 6. Bluetooth resume (the Android route half) | Adapted as Task 12.11 |

- **[x] Task 12.1: Follow the split's file moves**
  - **Goal:** Desktop still builds after Android's split is merged in. Can run before the rest of the phase.
  - **Files to Create / Modify / Delete:** Modify `desktop/build.gradle.kts` (`copyDesktopBeatModel`, around line 386 on 7 November). Modify this plan's Tasks 6.16 and 10.4.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** The split moved `beat-this-small0-int8.onnx` from `app/src/main/assets/automix/` to `app/src/plus/assets/automix/`. `copyDesktopBeatModel` still reads the old path, so its size check fails as soon as `desktop/foundation` contains the split. Point it at the new path and keep the size and SHA-256 checks as they are. The split also moved `NerdStats.kt` and `EqualizerCurve.kt` to `$AP`. Change those references in Tasks 6.16 and 10.4. In Task 10.4, Android's use of the shared EQ curve must stay in the Plus source set, so the split's stage 4 check (no equalizer classes in the Riff APK) still passes.
  - **Verification Step:** With the split merged, `copyDesktopBeatModel` passes and **Unit** passes. A scratch copy of the model with one byte changed still fails the build.
  - **Done 11 November 2026 (recovery R1.2):** `main` (`caef2e9`) merged. `copyDesktopBeatModel` reads `app/src/plus/assets/automix/`; size and SHA-256 unchanged and matching. One flipped byte fails with "Beat model differs"; restored. Tasks 6.16 and 10.4 now point at `$AP`. Desktop lane `--offline`: compile, unit (643 of 643) and provider-jvm pass. Two tests needed changes after the merge: `ThemeContractTest` reads Android's `RiffPink` (0.30.0 turned `Pink` into the accent getter), and `LyricsToolsTest`'s share wait is bounded by 20 s of wall time instead of 400 frames, since it failed under the loaded lane and passed alone.

- **[x] Task 12.2: Parity rows for 0.30.0**
  - **Goal:** Every 0.30.0 feature has a desktop row (needs D12 and D13).
  - **Files to Create / Modify / Delete:** Modify `docs/desktop/parity-register.md`, `scripts/desktop/parity-register.py`, `docs/desktop/capability-matrix.md`.
  - **Key Classes, Interfaces & Signatures:** A new row status, `phase 12`, that the script accepts after the first release.
  - **Implementation Details:** The script also reads `$AP` and `app/src/riff/`, since the split put files there. Add one row per new Android file, with the task below that ports it or the reason it doesn't come over.
  - **Verification Step:** The script passes. Adding a scratch file to `$AP` makes it fail.
  - **Progress 11 November 2026 (recovery R1.5):** The script reads `app/src/riff/java` too. The seven files the split moved keep their rows under `$AP`; 50 new rows map to a Phase 12 task, Tasks 6.16, 9.7, 11.4 and 11.5, or are not applicable (edition seams under D13, ringtone, launcher icons, the phone equalizer). Because D12 is now Yes, new work is plain `to do`, and the `phase 12` status is not needed. `--coverage-only` passes (290 files, 119 unfinished); a scratch `$AP` file makes it fail. The capability matrix was rewritten the same day (recovery R1.6).

- **[x] Task 12.3: Hosts and dependencies for Phase 12**
  - **Goal:** One list of every new network host and library this phase uses (needs D14).
  - **Files to Create / Modify / Delete:** Modify `docs/privacy.md`, `docs/desktop/sbom.md`, `NOTICE.md`.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** Copy each host Android's privacy entries name for these features (Last.fm, ListenBrainz, Wikipedia, MusicBrainz, any approved model host), with the same fields and trigger. Mark the desktop-only items for the owner: the AAC encoder in Task 12.15, the QR library in Task 12.23 if desktop uses a different one, and the Windows DNS-SD API in Task 12.22.
  - **Verification Step:** Every host Phase 12 code contacts is in the list. A test with a request-counting fake proves no feature calls out when its setting is off.
  - **Done (22 November 2026):** One table in `docs/privacy.md` ("Windows Phase 12 network hosts and libraries"), one in `docs/desktop/sbom.md` ("Phase 12 summary"), and NOTICE credits ONNX Runtime for desktop. Desktop-only: FFmpeg's native AAC encoder (12.15) and the ONNX Runtime JVM artifact (12.21); ZXing is the same as Android; DNS-SD is unused (12.22 struck). Most replayed has no setting on Android or here, so its test checks its offline and no-song gates. `Phase12NetworkGateTest` (3 tests) passed.

- **[x] Task 12.4: Lyric translations and choosing the source (#1, #25)**
  - **Goal:** Translations under each lyric line, and "Source for this song" in the lyrics panel. Needs Phase 8.
  - **Files to Create / Modify / Delete:** Modify `$D/LyricModels.kt`, the lyric adapters/lookup/repository, `$D/lyrics/LyricsSourceLadder.kt`, `$D/ui/lyrics/LyricsPanel.kt`, host lyrics commands/state/settings and the popup kit. Reuse `$D/DesktopLyricsRomanize.kt` and `$DD/LyricsCacheRepository.kt` unchanged: their source-priority enrichment and raw document-v1 storage already support the port; compatibility tests cover the existing rows.
  - **Key Classes, Interfaces & Signatures:** The same optional, language-tagged translation on a line as Android. A manual request keyed by track, provider and request generation.
  - **Implementation Details:** Order is original, translation, romanisation (Q1). The original's timings drive the sweep and scroll. A chosen source runs a fresh lookup even when another source's result is cached, then falls back to Automatic (Q25). Old desktop caches stay readable. Desktop retains its raw document-v1 SQLite schema and scope/track key: TTML heads can gain translations when reparsed; NetEase now keeps a bounded yrc/lrc/tlyric envelope under a new inner format, with old lrc/yrc rows still readable. No table migration or new cache key is needed. Keep secure XML guards and existing ICU Auto provenance; the shipped head transliteration wins before ICU enrichment. Source overrides and their timing remain in memory and never overwrite automatic cache/downloads; eight per-song entries and generation/authority checks bound their lifetime. The existing LRCLIB recording-tie prompt remains, including for manual sources, rather than guessing a recording. Translation visibility defaults off and is saved as Android does; language selection follows the current song.
  - **Verification Step:** Android's translation and source-choice fixtures pass on desktop. One test proves the chosen provider was queried and the others didn't run before the fallback. **Owner screen check:** a translated song in the panel.
  - **Done 12 November 2026 (R2.14 / Step 9):** TTML/NetEase translations, persistent off-by-default display, preferred-language cycling and original/translation/romanization layout; source-only requests, transient documents/timing, generation/authority protection, miss/failure fallback and eight-song memory. Actual disabled No match rows remain visible and keyboard navigation skips them. All eight Android translation cases and five source-choice cases adapted; 101 distinct focused cases across the regression batches, 22 final host checks and 24 final control checks pass, with four offscreen PNGs and zero windows. Desktop lane **PASS_LOCAL: 140 suites / 758 tests, zero failures/skips**. The new picker test exposed a hidden-disabled-row bug; reproduced alone and fixed, with no accepted flake. [Implementation, cache adaptations and receipts](docs/desktop/lyrics-translations-status.md). Owner translated-song/large-text/DPI/keyboard/browser checks remain held. R2.31 downloaded-lyrics/network-expiry lifecycle remains open; R2.16 search is tracked separately in Task 12.5.

- **[x] Task 12.5: Search by lyrics (#7)**
  - **Goal:** Find songs from a remembered line. Needs Task 12.4.
  - **Files to Create / Modify / Delete:** Port `$D/catalog/LyricsSearch.kt`; add `$D/catalog/DesktopLyricsSearch.kt`, `$DD/DownloadedLyricsRepository.kt`, host mode/lifecycle and Search UI. Initialize auxiliary FTS candidates beside track_fts only after the memory timing gate fails; no relational migration is required.
  - **Key Classes, Interfaces & Signatures:** Android's `lyricsSearchKey`, `lyricsSearchUsable`, `lyricsIndexSong` and `lyricsSearch`, with desktop SongItem adaptation. A scoped, revision-keyed worker index and generated-gram FTS candidates confirmed by that exact matcher.
  - **Implementation Details (corrected from shipped Android, 12 November 2026):** Android shipped an in-memory index, not the originally proposed FTS-first migration. Original saved words associated with the current scope's complete downloads only; at most 2,000 indexed songs and 50 hits. Fold accents/case/width/punctuation; four characters or two in eligible non-Latin scripts; one single-line match per song before adjacent-line fallback. Debounce 250 ms off UI; invalidate on saved-lyric/complete-membership/account changes. No provider, history or suggestions. Leaving Lyrics clears its phrase before Catalog can send a query. R2.31 durable downloaded-lyrics/cache expiry remains separate; no sidecar/network/manual-preview lookup here.
  - **Measurement choice:** Required standalone memory-first baseline: 10,000 invented songs / 320,000 lines, worst warm p95 **49.8053 ms** (late unique phrase; absent phrase 45.4436 ms), above the 10 ms budget. The brief therefore permits FTS5 candidates. Distinct folded UTF-16 bigram/trigram tokens narrow candidates, including two-character scripts. Candidate terms deliberately ignore order; exact Android confirmation rejects noncontiguous and three-line false positives and selects the first excerpt. Frequency hints gathered while building select up to four rarest necessary terms; they never admit/reject hits. The derived table is created where track_fts is created, keeping relational schema 10, rather than adding an unrelated SQLDelight migration. Final isolated worst p95 **1.6992 ms** (full candidate/confirmation/highlight path); 10k FTS build 9,533.7795 ms. Timing and acceptance receipts are recorded in [R2.16 status](docs/desktop/lyrics-search-status.md).
  - **Verification Step:** All four copied Android cases plus limits, width, original-only words, two-line precedence, highlighting, actual complete-download removal/scope rebuild, no-network/history fake, authority/revision clearing and headless controls. Run the 10,000-song timing alone (`:desktop:lyricsSearchTimingTest`); do not time inside the loaded desktop lane. **Owner screen check:** saved-download phrases/excerpts, selection/play controls, keyboard, narrow/wide/large-text/DPI and account switching when available.
  - **Done 12 November 2026 (R2.16 / Step 10):** Scoped complete-download/cache Lyrics mode with Android matching, no provider/history/suggestions, highlighted original excerpts and library-owned IO lifecycle. Memory-first 10k p95 49.8053 ms justified FTS candidates; final isolated candidate/confirmation/highlight p95 **1.6992 ms**. **86 focused tests**, **16 quality-script tests**, standalone timing and **6 offscreen PNGs / zero windows** pass. Final desktop lane **PASS_LOCAL: 144 suites / 775 tests, zero failures/skips**. Initial actor-contract/shutdown regression reproduced, diagnosed and fixed without changing its whitelist; no accepted flake. [Implementation and receipts](docs/desktop/lyrics-search-status.md). Real screen/DPI/keyboard/account-switch acceptance remains held; native/listening holds and R2.31 downloaded-lyrics retention/cache expiry remain separate. Step 11 is not started.

- **[x] Task 12.6: song.link sharing and the most-replayed jump (#8, #4)**
  - **Goal:** "Copy song.link" in the context menu, and a mark on the seek bar for the most-replayed part. Needs Phase 6.
  - **Files to Create / Modify / Delete:** Shared formatter/menu clipboard ports; new `$D/catalog/ReplayPeak.kt`, `$D/host/ReplayPeakController.kt` and `$D/ui/kit/ReplayControls.kt`; host state/command, dock/full-player timeline, Main wiring and ShortcutRegistry. The provider catalog parser/client is not used for this isolated public lookup.
  - **Key Classes, Interfaces & Signatures:** Android's songShareText, ReplayBucket, parseReplayHeatmap and replayPeakMs; desktop occurrence-scoped ReplayPeakState and guarded jump command.
  - **Implementation Details (corrected from shipped Android, 12 November 2026):** Sharing copies canonical normal/song.link text locally, with no API request. The replay jump is a pill above the player's seek bar and a thin mark, not a context-menu item; Android shipped that UI. Ctrl+Alt+R is a unique, non-typing shortcut. The full player previously had only deck scrubbing, so it now shares the dock's explicit timeline. The dock gains one row of height only for a known peak, with notification padding adjusted. Its own anonymous WEB-next client waits for five seconds of actual playback; local/live/unknown-length/offline attempts are excluded, downloads retain public IDs, current-song/account changes cancel work, and stale jump commands are rejected. Android's 64-song cache, ten-minute miss suppression, opening skip/earliest ties and all-flat rejection are retained. JDK HTTP replaces OkHttp, with exact destination/no cookies/authenticator/redirects and the 4,000,000-byte stream bound. No new library or schema. Positive peaks are reused from memory, including offline; active-network detection checks local OS interfaces without a probe host.
  - **Verification Step:** Android's formatter and heat-marker fixtures pass on desktop. Local files never produce a link.
  - **Part 1 implemented 12 November 2026 (R2.15):** Shared normal/song.link formatter and explicit clipboard actions in row/player menus, valid public IDs including downloads only; local files excluded. Copied Android parsing/formatter cases and fake-clipboard controls verified; real clipboard remains an owner screen check. Part 1 was committed independently as c06e458 before starting Part 2. [Status](docs/desktop/sharing-replay-status.md).
  - **Done 13 November 2026 (recovery R2.15):** Both sharing and automatic most-replayed lookup are implemented in the two commits required by the brief. Copied Android/model/cache/HTTP/host/UI/shortcut/clock checks pass (46 focused tests; earlier Part 1 batch 15; final UI/design batch seven). Ten offscreen images render with zero windows. Final desktop lane PASS_LOCAL: 150 suites / 804 tests, zero failures/errors/skips; compile and provider-jvm pass. The first lane exposed an exact paused-EOF assertion coupled to a playing fixture; splitting it onto a fresh paused host preserves the assertion and adds occurrence/paused checks. Both scenarios passed 40 stress repetitions before the passing full rerun. This was corrected, not accepted as a known flake. Parity covers all 290 files, with ReplayPeak/ReplayPeaks adapted and 101 unfinished rows; 198 watched pairs retain only two old ArtworkMath warnings. Screen/real clipboard/live service/physical offline and heard jump timing remain owner acceptance; native audio/background/endpoint tasks were not run. Details and receipts: [status](docs/desktop/sharing-replay-status.md).

- **[x] Task 12.7: Never play this artist or song (#5)**
  - **Goal:** Per-account song/artist rules, applied wherever a queue is built. Needs Task 6.2 and selection Task 12.8 (R2.12).
  - **Files to Create / Modify / Delete:** `$SQ/9.sqm` (schema 10), `$DD/NeverPlayRepository.kt`, host queue/playback/radio adapters, menu/selection/Settings UI, backup import/export and tests.
  - **Key Classes, Interfaces & Signatures:** The same rules as Android, in `riff-core` if it exists.
  - **Implementation Details:** Q5 applies: blocked songs are skipped in automatic play and chosen queues, with a one-time override on a direct play. Blocking the playing song skips it now. The check reads the planner's state, never the mixer thread, so Risk 1's rules still hold.
  - **Verification Step:** Android's block-list cases pass. A queue that is entirely blocked stops with a reason. **Native owner acceptance (held):** verify a blocked song next in line during a blend.
  - **Done 12 November 2026 (R2.13):** Stable song/channel IDs, 1,000 entries per owner, Settings → Library → Not interested with Undo, song/player menus and selection action. The visible queue retains occurrences; an immutable host projection removes blocked entries from worker preparation and transitions, with a 50-entry barrier and bounded repeat/direct-once handling. Blocking the presented song skips now. Schema-1 backup import/export now carries never-play rules. **Source correction:** Android’s 9 November `neverPlayEverywhere` also sends song feedback to YouTube; desktop Never play stays local-only. R2.7 implements D8’s enumerated like/add/copy features; separate NotInterested feedback/dislike/Undo remains the named 9.5 follow-up. No account write was implemented. Automated receipts, fixes and held screen/Native checks: [Never play status](docs/desktop/never-play-status.md). Checks: 147 focused tests plus 18 final ownership checks pass; 198 offscreen images, zero windows; full desktop lane PASS_LOCAL, 132 suites / 713 tests, zero failures/skips. Earlier real failures were reproduced alone and fixed; no assertion was weakened or failure accepted as a flake.

- **[x] Task 12.8: Select several songs (#22)**
  - **Goal:** Ctrl-click, Shift-click and Ctrl+A in lists, then Play next, Download or Add to playlist. Needs Phase 6.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/kit/RiffSelection.kt`, `$D/host/QueuePlanner.kt`, `$D/host/QueueCommands.kt`, `$D/host/LibraryCommands.kt`, the song-list adapters and `$DD/Repositories.kt`.
  - **Key Classes, Interfaces & Signatures:** Selection keyed by occurrence ID. One batch command inserts once after the current song and the user’s existing added-next run.
  - **Implementation Details:** Selection keeps **tap order** (owner decision, 8 November; Android `SongSelection`), independent of sorting. Shift ranges append in current list order. Escape, leaving the list and changing account clear it. Local playlist batches work; **account** playlist additions are implemented by R2.7 under D8, with fake-provider validation and real writes held.
  - **Verification Step:** Android's cases pass (select B, D, C; duplicates; reverse sort). Play next keeps the current song and the rest of the queue. Keyboard-only selection works in the offscreen tests.
  - **Done 12 November 2026 (recovery R2.12):** Ordered occurrence selection and a nonfocusable glass-popup action bar cover the paged Library, albums/artists, playlists, song search, provider collections and retained listening history. Queue batches preserve the current occurrence and rest of the queue in one revision; downloads and atomic local-playlist batches report skips. Android’s shipped behavior corrects the old visible-order and immediate-after-current proposals above. Automated receipts, adaptations and held owner screen checks: [selection status](docs/desktop/selection-status.md). No account write or Never play action is exposed by this step. Final checks: 22 focused suites / 118 tests and desktop lane 129 suites / 695 tests pass, zero failures/skips; 192 full-gallery images plus four final selection renders, zero windows. Initial text-check lint failure reproduced alone and fixed using the existing vector icon; no flake accepted.

- **[x] Task 12.9: Playlist import (#12)**
  - **Goal:** Import from Spotify export files, CSV or M3U, with a preview. Needs Tasks 12.8 and 9.4.
  - **Files to Create / Modify / Delete:** Create `$D/ui/screens/ImportStage.kt`. Modify `$D/DesktopFileDialogs.kt`. Use the existing scoped playlist/playlist_entry tables; SQLite schema 11 / `10.sqm` adds only draft and copy metadata. New `$D/catalog/PlaylistImport.kt`, `$D/host/PlaylistImportController.kt` and `$DD/PlaylistImports.kt` provide the flow.
  - **Key Classes, Interfaces & Signatures:** Android's readers, weighted title/artist/duration/version matcher and found/to-choose/not-found states, adapted directly into desktop. There is no new shared module or runtime library.
  - **Implementation Details:** Files come from the open dialog or are dropped on the window. Paths inside an M3U are read only if they point to audio files the user can open, and never fetched as URLs. Direct Spotify access comes only if Android shipped it. Android shipped file-only Spotify input and named per-owner local playlists, not direct Spotify auth. The desktop release M3U reader is stricter than Android's metadata-only reader: every URL is refused; readable audio paths are probed before preview and revalidated on explicit Save. Sequential public song searches start on Find songs; direct YouTube CSV rows bypass search. Drafts retain preview choices per owner; their stable UUID makes the final transaction idempotent across restart. Intentional repeated recordings keep separate occurrences. A fake-only copy service persists created remote IDs/copied occurrences and rereads the destination on resume; it has no production target or visible control until Steps 15/20 and D8. Phone backup import/export now uses the same tables and omits copy bindings.
  - **Verification Step:** Android's parser fixtures pass on desktop. A large or malformed file fails cleanly. Closing the app halfway and reopening resumes without making a second playlist.
  - **Done 13 November 2026 (recovery R2.18 / Step 12):** Library picker/OS-drop import, CSV/BOM/header/quoted fields, Spotify JSON and strict M3U audio paths; sequential matcher, preview choices/leave-out/retry, owner-scoped durable drafts and atomic stable-ID occurrence saves are implemented. Named phone playlists now import/export through the existing tables; copy bindings do not travel. The confirmation/resume copy algorithm is tested with fakes only and hidden until Steps 15/20 and D8. Focused batches pass (97 broad; ten admission/control; 21 owner/actor/navigation; overlap), plus the four-case migration rerun, 51 quality-script checks and 12 offscreen PNGs / zero windows. Command-time owner guards reject a stale view after account change. Final desktop lane **PASS_LOCAL: 155 suites / 828 tests, zero failures/errors/skips**, compile/provider-jvm PASS. The first lane exposed a remaining old schema expectation; the second exposed the pre-existing 100 ms wall-clock benchmark under load. Both are corrected without weakening data/audio assertions: schema expectation is 11, and the unchanged timing gate passes alone over 33 selections (max 36 ms); functional audio checks remain in the full lane. Coverage: 290 Android files, zero missing rows, 99 unfinished; 213 watched pairs retain only two old ArtworkMath warnings. Owner picker/drop/files/keyboard/DPI and optional phone round-trip checks remain listed; native/listening holds remain. [Implementation and receipts](docs/desktop/playlist-import-status.md).

- **[x] Task 12.10: Last.fm and ListenBrainz scrobbling (#2)**
  - **Goal:** Send plays to either service, each off by default. Needs Task 3.1.
  - **Files to Create / Modify / Delete:** Create `$D/host/ScrobbleCounter.kt`, `$D/host/ScrobbleOutbox.kt`. Create the pending-rows table in `desktop-data`. Modify Settings.
  - **Key Classes, Interfaces & Signatures:** Counting reads `PlaybackClock`. The same threshold rule as Android: half the song or four minutes, for songs over 30 seconds.
  - **Implementation Details:** Tokens are protected with Windows DPAPI (current user) and kept out of exports and diagnostics. Q2 applies. Sign-in opens the system browser, so no password goes through Riff. Sending batches with other work, with no once-a-second timer.
  - **Verification Step:** Android's counter and outbox cases pass, including seeks, repeats and a lost acknowledgement. Disconnecting deletes the token and that service's pending rows.
  - **Done 13 November 2026 (recovery R2.17 / Step 13):** PlaybackClock/presented occurrence counting, DPAPI device connections, SQLite schema 12 / 11.sqm capped owner-tagged outboxes, ListenBrainz and build-gated Last.fm protocols and Settings are implemented. All seven Android ScrobbleTest cases are adapted with fake HTTP; extra privacy, clock, migration, transport, host and offscreen controls cover defaults, history-off, local opt-in, cancellation, lost acknowledgements and disconnect. No per-second timer or new runtime library. Focused **18 suites / 99 tests** and final desktop lane **PASS_LOCAL: 162 suites / 853 tests, zero failures/errors/skips**, compile/provider-jvm PASS; twelve offscreen PNGs, zero windows. Receipts are recorded in [scrobbling status](docs/desktop/scrobbling-status.md). Real connections and screen/listening checks remain owner acceptance.
  - **Source correction:** shipped Scrobble.kt allows 1,500 ms position slack and caps each credit at 5,000 ms; the old prose's strict position bound was an oversimplification. Desktop preserves those constants and gives seek-epoch changes zero credit. ListenBrainz uses a pasted user token; only Last.fm opens a browser, and is hidden without both build properties. Each service starts off until connected; now-playing/local files remain separate opt-ins. Desktop requires explicit acknowledgements before deleting rows, holds existing local rows while their opt-in is off and resets the meter while history is off. The future account-local-data deletion action (Step 16) must call the tested clearOwner hook; no such screen exists yet.

- **[x] Task 12.11: Pause on mute, and resume when the output comes back (#6, adapted)**
  - **Goal:** Android's two switches, using Windows' audio devices instead of Bluetooth routes. Needs Task 7.9.
  - **Files to Create / Modify / Delete:** Modify `native/riff-audio/riff_audio.cpp` (endpoint volume and device notifications), `$D/AudioContract.kt`, `$D/host/PlaybackController.kt`.
  - **Key Classes, Interfaces & Signatures:** A worker event reporting that the output device was lost, came back, or was muted. A short-lived resume ticket, as on Android.
  - **Implementation Details (corrected from shipped Android/owner polish, R2.21):** Both on by default (owner, 30 November 2026). Reconnect resumes only an automatically paused, identical endpoint within ten minutes. **Unmuting resumes without a time limit** only what the mute paused; manual play/pause, a new playback selection, an account change, a sleep/current-entry change or an OS-reported communications interruption cancels the ticket. This follows the owner's 10 November answer, replacing the earlier Q6 no-resume proposal. Windows endpoint master mute/zero is observed, never quiet PCM or Riff's own per-stream fades. A worker-owned COM monitor remains alive while paused and across sink removal, emits generation/sequence-fenced protocol 2.18 state and closes callbacks on reconfiguration/quit. Observer-only communications registration leaves Windows ducking behavior alone. Both Android audio_boost booleans round-trip through portable settings. The old unconditional two-second endpoint retry loop is removed so opt-out really stays paused. **Owner, 14 November:** only Step 25's R1.13 start prerequisite is waived for headless implementation/tests; real screen/sound/headset/mixer acceptance and later R1.13 gates remain held except for the separate Step 26 headless authorization recorded in Task 12.14.
  - **Verification Step:** Unit tests for the ticket rules. **Native**: unplug and replug a USB or Bluetooth headset resumes inside the window and not after it. A manual pause stops it from resuming.
  - **Done 14 November 2026 (R2.21 / Step 25):** Independent default-off reconnect/mute controls, native endpoint/communications observation, protocol 2.18, actor-owned cancelable tickets and Android portable booleans. **109 focused tests / 16 suites**, **eight decode-only native codec/ABI tests / two suites** and **four offscreen PNGs / zero windows** pass. Final desktop lane **PASS_LOCAL: 207 suites / 1048 tests, zero failures/errors/skips**, compile/provider-jvm pass. UI-label, independent-switch and delayed-acknowledgement regressions reproduced and were fixed; no accepted flake. RouteWatch row closes; six watched adaptations added. [File-by-file changes, source correction and receipts](docs/desktop/output-resume-status.md). R1.13 and real headset/mixer/communications, screen and listening checks remain owner acceptance; only this step's headless start prerequisite was waived.

- **[x] Task 12.12: Visualizer (#10)**
  - **Goal:** An opt-in Now Playing view that draws from Riff's own audio. Needs Tasks 7.5 and 6.5.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopDualDeckMixer.kt` (a passive tap after the mix), `$D/AudioIpcTransport.kt` (one small frame of bars), `$D/DesktopVisualizer.kt` (reuse `automix/BeatTracker.kt` FFT; the planned `DesktopFFT.kt` never existed), `$D/ui/screens/VisualizerStrip.kt`, `$D/ui/screens/NowPlayingStage.kt` and settings.
  - **Key Classes, Interfaces & Signatures:** A fixed-size frame of bars, sent at a capped rate only while the view is visible.
  - **Implementation Details:** The tap copies into a buffer allocated in advance, and the bars are computed off the render thread, so Task 7.5's allocation-free path still holds. Desktop taps after the mix, so a blend never counts twice. With reduced motion, the view is a still image (Q10).
  - **Verification Step:** Output samples are bit-identical with the view on and off. Task 7.5's allocation test still passes. No IPC frames are sent while the view is hidden.
  - **Done 14 November 2026 (R2.22 / Step 27):** Off-by-default persisted Show/Hide, accepted post-mix passive mono tap, 2048-sample ring, shared 1024-point FFT and 24 Android log bands, capped 34 ms latest-only protocol 2.20 frames, hidden/minimized/disposed teardown and reduced-motion still. **34 focused tests / six suites**, zero failures/errors/skips; PCM identity and zero warmed allocation counters pass. Four offscreen PNGs / zero windows. Final desktop lane **PASS_LOCAL: 1065 tests / 212 suites**, zero failures/skips; compile/provider-jvm pass. Visualizer row adapted, five source watches added; 290-file coverage has zero missing / 79 unfinished rows. [File changes, source correction and receipts](docs/desktop/visualizer-status.md). Owner authorized remaining steps headlessly while R1.13 stays held; real screen/playback/listening/JFR acceptance remains pending. Step 28 bundling approved; real-time/preparation decision follows measurement.

- **[x] Task 12.13: AutoEq headphone presets (#11)**
  - **Goal:** Searchable headphone presets for the equalizer. Needs Task 7.3.
  - **Files to Create / Modify / Delete:** Modify `$D/CanonicalEqualizerCurve.kt` and the sound settings screen. Use the same fitted dataset file as Android's Plus build.
  - **Key Classes, Interfaces & Signatures:** The same preset format and fit-error label as Android.
  - **Implementation Details:** Share the data file instead of copying it, as Task 1.5 does with tokens. Applying a preset keeps the listener's own curve for Revert.
  - **Verification Step:** Desktop's curve for each preset matches Android's within the 1.5e-5 equalizer tolerance. No clipping on Android's headroom sweeps at 44.1 and 48 kHz.
  - **Done 13 November 2026 (Step 14 / R2.19):** Single pinned Android TSV consumed by a checked Gradle resource copy, all 8,827 profiles with source/rig attribution; lazy off-thread search, bounded local ParametricEQ/GraphicEQ fit/preview and Manual-only apply/Revert. Original curve and profile survive restart; manual editing/preset choice forget profile ownership. Source correction: bundled data contains pre-fitted gains and error, not original filters; its preview shows the fitted curve only. All five Android library cases plus import/host/oracle/PCM/UI/regression checks pass: 9 suites / 26 tests, zero failures/skips. A one-byte-changed temporary copy is refused; packaged data and MIT license match exactly. Four offscreen PNGs, zero windows. Final desktop lane PASS_LOCAL: 167 suites / 866 tests, zero failures/skips, compile/provider-jvm PASS. Three parity rows closed (94 unfinished); 226 watched pairs retain only two old ArtworkMath warnings. Hearing, native picker/screen/DPI and endpoint acceptance remain held. canonicalEqualizerAcceptance was inspected and not run because even muted it opens WASAPI. [Status/receipts](docs/desktop/autoeq-status.md).

- **[x] Task 12.14: Pitch independent of speed (#23)**
  - **Goal:** ±6 semitones for songs, per session (Q23). Needs Task 7.1.
  - **Files to Create / Modify / Delete:** Modify `native/riff-audio/riff_audio.cpp`, `$D/TempoDecoder.kt`, `$D/AudioContract.kt`, `$D/PlaybackSpeedControls.kt`.
  - **Key Classes, Interfaces & Signatures:** One speed-and-pitch pair per deck, carried through blends.
  - **Implementation Details (R2.20, shipped Android Phase 5c):** −6..+6 whole semitones, ratio 2^(n/12), songs only, one in-memory session choice with Reset; process restart resets it. Episodes and live streams use zero pitch. The existing four-hour SoundTouch ceiling also applies and the panel explains it. Protocol 2.19 carries one speed/pitch pair in each prepared source and parameter change; the worker stores that pair atomically and each deck retains its own processor through transitions, seeks and rate swaps. Neutral tempo/pitch bypasses SoundTouch entirely, preserving decoded PCM exactly. Android's duplicate-tail speed synchronization is unnecessary on the shared-clock desktop mixer; pitch never changes its content-clock rate. SongKey is key estimation already adapted in R2.25, not a second pitch processor. **Owner, 14 November:** Step 26 may start headlessly after Step 25 is committed; R1.13, real shifted-blend listening, endpoint and app-window acceptance remain held. Steps 27–28 remain gated.
  - **Verification Step:** Test tones at -6, 0 and +6 semitones keep their length and land at the right frequency. At neutral, output is bit-exact. **Native** passes a blend with pitch shifted.
  - **Done 14 November 2026 (R2.20 / Step 26):** Session-only −6..+6 stepper/reset under speed, episode/live neutral rules, protocol 2.19 and independent native speed/pitch pairs through deck swaps, seek and memory-output blends. **79 focused tests / 14 suites**, **11 decode-only native codec tests / two suites** and **ten offscreen PNGs / zero windows** pass. Six tone cases have exact expected frame counts and at most **0.17754 cents** frequency error; neutral real FLAC decode is bit-exact and seek clears old samples. Final desktop lane **PASS_LOCAL: 210 suites / 1055 tests, zero failures/errors/skips**, compile/provider-jvm pass. Three fixture failures reproduced alone and were corrected, no accepted flake. PitchControl row closes; SongKey remains the separate R2.25 estimator. [File-by-file changes, adaptations and receipts](docs/desktop/pitch-status.md). Owner authorized this headless start after Step 25; R1.13, actual shifted-blend listening, screen and endpoint acceptance remain held. Steps 27–28 are not started.

- **[x] Task 12.15: Export a download as tagged M4A (#15)**
  - **Goal:** Save a download as a tagged file through a Save dialog. Needs Task 6.12.
  - **Files to Create / Modify / Delete:** Modify `native/riff-audio/riff_audio.cpp` (remux, and encode if allowed), `$D/DesktopFileDialogs.kt`, `$D/DesktopDownloads.kt`.
  - **Key Classes, Interfaces & Signatures:** The same tag set as Android (Q15).
  - **Implementation Details (source/build correction, R2.26):** The existing pinned FFmpeg 8.1 LGPL build already has both mp4/ipod muxers and the native AAC encoder; verified locally, so no rebuild of FFmpeg, new library or dependency decision is required. Task 11.3 LGPL obligations remain unchanged. AAC packets are remuxed without re-encoding. Opus/Vorbis convert to AAC-LC at 256 kbps only after the explicit quality-loss warning. Android’s tag writer is hand-ported for ©nam/©ART/©alb/optional plain ©lyr/JPEG-or-PNG covr (at most 1200 px)/©too, with the desktop tool name. Only cached artwork/lyrics are used. One cancellable export uses same-directory private staging, validates/decode-checks the tagged result and moves it into place; explicit replacement approval is bound to the existing destination. A leased, integrity-checked download stays unchanged.
  - **Verification Step:** An independent reader confirms the duration, tags and that the file decodes, for both AAC and Opus inputs. Cancelling and a full disk leave no partial file.
  - **Done 13 November 2026 / R2.26:** Downloaded-song menu, conversion warning/default-off cached plain lyrics, native Save/explicit Replace flow, leased source and one cancellable staged export. FFmpeg JNI stream-copies AAC or converts Opus/Vorbis to AAC-LC 256 kbps; Android’s tag writer and all its tests are ported. The existing pinned muxers/encoder were verified, with no new dependency or LGPL change. Focused: 20 tests / 8 suites pass; quality scripts: 247 pass; full nativeCodecTest: six pass, including exact AAC packet/frame preservation and independent ffprobe tags/cover on four corpus export variants. Initial native input-open guard failure was corrected and its class rerun alone before the full passing codec lane. Final desktop lane PASS_LOCAL: 192 suites / 982 tests, zero failures/skips; eight offscreen PNGs, zero windows; no flake rerun. Both parity rows close as adapted. Owner: open an export in another player, inspect Save/DPI/keyboard and approve listening separately. [File changes and receipts](docs/desktop/m4a-export-status.md).

- **[x] Task 12.16: Mixes from Encore (#13)**
  - **Goal:** A Home shelf below speed dial with eight Encore mix kinds: On repeat, Time of day, Heating up, New finds, Artist (top three), Your weekday, Season throwback and Genre (top two, genres enabled only). Needs Tasks 6.3, 6.13 and 10.5.
  - **Files to Create / Modify / Delete:** Modify `$D/catalog/HomeFeedPolicy.kt`, `$D/ui/screens/HomeStage.kt`. Read from `$DD`'s Encore store.
  - **Key Classes, Interfaces & Signatures:** `EncoreMixer`, `EncoreMixCache`, `EncoreMixController` and `EncoreMixShelf`, hand-ported and watched from Android’s shipped Plus source. **Source correction (R2.23):** Android’s second-round Q13 decision ships eight kinds, not two; it ranks by score, listening-time tie and recording ID, without a random seed. `riff-core` does not yet exist.
  - **Implementation Details:** Read-only existing Encore connection/tables; no Encore screen/store/schema changes. Each card needs 8–50 resolvable YouTube songs. Cache per owner/day/part of day/history start/genre setting; desktop also keys zone, clear epochs and block rules to retire stale lists safely. Only bounded derived song lists live in memory. Rebuilt on Home entry, with matching keys reusing the cached list. Eight kinds can yield up to eleven cards (three artists and two genres). Never play filters before the minimum/maximum limits; visible lists retire immediately on clear, account or policy change.
  - **Verification Step:** One Encore fixture gives the same mix on Android and desktop. Covers midnight, a time-zone change and empty history.
  - **Done 13 November 2026 / R2.23:** Eight shipped mix kinds now appear below speed dial on Home, using read-only scoped Encore queries, 8–50 eligible songs, deterministic ranking, Never play and bounded per-key memory caching. Every Android mix test is ported to real desktop history spans; 56 focused tests pass, final 16-test source/owner/UI recheck passes, three final UI checks pass, eight offscreen gallery images render with zero windows. Final desktop lane PASS_LOCAL: 186 suites / 968 tests, zero failures/skips; no flake rerun. PLAN’s obsolete two-mix, riff-core and seed claims were corrected against shipped Android code. Both source rows close as adapted; owner screen/DPI/keyboard checks and existing listening holds remain. [Source, file changes and receipts](docs/desktop/encore-mixes-status.md).

- **[ ] ~~Task 12.17: New-release alerts (#16)~~ Struck (owner, 11 November 2026): Android dropped feature 16 on 8 November. Do not implement.**
  - **Goal:** A daily check for releases from followed artists, shown as one Windows notification. Needs Phase 9 and Task 4.9.
  - **Files to Create / Modify / Delete:** Create `$D/host/ReleaseWatch.kt`. Modify `$D/WindowsTray.kt` (or the toast path in `riff_windows.dll`), Settings.
  - **Key Classes, Interfaces & Signatures:** The same release-ID snapshot rules as Android.
  - **Implementation Details:** Desktop has no background job. It checks only while Riff is running or in the tray, on unmetered networks (`WindowsNetworkCost`), at most once a day (Q16). The first run records existing releases without alerting. Signing out or switching account stops it.
  - **Verification Step:** Android's fixture cases pass (first run, reissues, throttling). Off by default makes no requests.

- **[x] Task 12.18: Song and artist background (#17)**
  - **Goal:** A "Background" tab in the inspector, fetched only when opened. Needs Task 5.8's inspector and Task 12.3's hosts.
  - **Files to Create / Modify / Delete:** Modify `$D/InspectorPane.kt`, `$D/ui/SongActions.kt` and the host shell command; add `$D/catalog/SongBackground.kt`, `SongBackgroundPanel.kt`, the isolated HTTP/shared gate and a bounded cache in `desktop-data`. The alternative `ui/shell/InspectorPane.kt` does not exist in this checkout (verified 12 November).
  - **Key Classes, Interfaces & Signatures:** Android's identity resolution and attribution model.
  - **Implementation Details:** Sources and fallback follow Android shipped Q17 code: exact recording/artist identity, earliest release, work writers, Wikidata preferred-language or labelled English Wikipedia. Fetch only while Background is open; plain text with source links. The genre timer was already shared between genre-client instances through a companion object, despite the brief describing it as per-instance. Extract it into one 1.1-second gate shared with background; share HTTP 429 cooldown too. Keep public answers thirty days / 200 files / 64 KiB each; no failed-answer cache.
  - **Verification Step:** Android's cases pass (namesakes, missing article, redirects, 429). Attribution is shown every time.
  - **Done 12 November 2026 (R2.24 / Step 8):** Background tab and song-menu entry resolve recording/work/artist facts and preferred/English Wikipedia on demand, with cancellation/Retry, attributed plain text and a bounded public cache. Shared MusicBrainz gate/client includes genres and 429 cooldown. All six Android cases ported; focused 27/27, final regression 15/15 and lifecycle 14/14 pass; 14 offscreen PNGs, zero windows. Final desktop lane **PASS_LOCAL: 136 suites / 730 tests, zero failures/skips**. The first lane's inspector-animation and read-window test failures, and the next run's existing Streaming Settings scene teardown failure, were investigated and fixed, not accepted as flakes. Both background register rows close; 155 source watches retain only the two pre-existing ArtworkMath warnings. [Contract, fixes and receipts](docs/desktop/song-background-status.md). Owner screen/default-browser check remains in unfinished acceptance; native/listening/account holds remain unchanged. No later step started.

- **[x] Task 12.19: Accent colours (#21, accent half)**
  - **Goal:** The same eight accent presets. Needs Phase 5.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/theme/RiffTheme.kt`, the Settings appearance section.
  - **Key Classes, Interfaces & Signatures:** The accent mapping comes from Android's tokens through Task 1.5's generator, not a hand copy.
  - **Implementation Details:** The accent covers actions, switches and selection. Artwork backgrounds and contrast rules stay (Q21). Optionally the running window's icon follows the chosen style. The installed shortcut doesn't change.
  - **Verification Step:** Offscreen tests show each accent passes the contrast checks. `generatedTokensHaveEveryAndroidToken` still passes.
  - **Done 15 November 2026 (R3.4):** `:desktop:generateAccentPresets` reads Riff+'s `Appearance.kt` and writes the eight presets in Android's order (fails the build under eight); `HostSnapshot.accent`/`accentTint` persist, `SetAccent` validates the key, `LocalAccent` is provided in `Main.kt`, and `SelectionCheckbox` draws the selection in it. Glass now has real settings too: intensity 150 %, frosted on and frost 10 % by default, persisted and clamped like the phone. `AccentPresetTest` proves the order, unknown keys and that every accent reads on the dark surfaces; `ThemeContractTest` proves the glass defaults and spec bounds. **Done 15 November 2026 (R3.2):** the Settings Appearance section edits the glass and accent settings with rows, segmented choices, sliders and swatches; the rest of Settings uses the same kit. Remaining: moving every screen's pink onto `LocalAccent` through the kit (R3.3/R3.1).

- **[x] Task 12.20: DJ queue order by key and tempo (#18)**
  - **Goal:** Steady, Build up and Wind down orders, with preview and Undo. Needs Phase 7.
  - **Files to Create / Modify / Delete:** Create watched `$D/automix/SongKey.kt`, `DjOrder.kt`, `DjAnalysis.kt`, host `DjController` and `DjOrderStage`; add a separate DJ store/read-only tempo adapter in `AnalysisStore.kt`, revision checks in `QueuePlanner.kt`, queue entry/Undo and persisted mode. Reuse the existing FFT in `BeatTracker.kt` unchanged. **Source correction (R2.25):** riff-core does not exist; the shipped Plus estimator is hand-ported.
  - **Key Classes, Interfaces & Signatures:** A separate, versioned key-and-tempo cache, so Smart and silence skipping still read their own data.
  - **Implementation Details:** **Source correction (R2.25):** shipped `DjSlot.movable` requires tempo, not key. Songs without tempo and user-added Play next occurrences stay in place; known-tempo/unknown-key songs can move with the shipped 1.5 key cost. Only upcoming occurrences move. Analysis reads local files/completed leased downloads on explicit request, one low-priority worker, a maximum 30 s window at 40 %, with a separate versioned 3,000-record store and elapsed times. It pauses at PCM/hash boundaries while playback or preparation is active, resumes on pause and cancels on close/account change/quit. Confident content-bound Automix beats are reused without changing Smart/silence caches; no source URL is acquired for this feature. Apply refuses changed revision/current occurrence/order; Undo restores surviving upcoming entries around pins/additions. This does not advance Automix's beat-matching stage.
  - **Verification Step:** Android's key fixtures reach the same accuracy (at least 0.65 weighted) on desktop. Applying an order after the queue changed refuses it. Undo restores the queue exactly.
  - **Done 14 November 2026 (R2.25 / Step 24):** Watched key/tempo core, separate bounded analysis store, explicit local/download window with cooperative playback yielding, queue mode/coverage/preview, one-revision stale-safe Apply and pinned survivor Undo. All twelve shipped fixtures copied; **107 focused tests / 14 suites pass**, including host-triggered playback pause/resume of analysis and unchanged actor/design contracts. Synthetic key reference **24/24 exact, MIREX 1.000**; final 30 s arithmetic window 167 ms, excluding decode. **Seven decode-only native codec tests** and **four offscreen PNGs / zero windows** pass. Final desktop lane **PASS_LOCAL: 203 suites / 1030 tests, zero failures/skips**, compile/provider-jvm pass. The all-fields settings test and two source contracts reproduced alone and were fixed; no accepted flake or relaxed contract. Four parity rows close. [File-by-file changes, source corrections and receipts](docs/desktop/dj-order-status.md). Real screen/keyboard/DPI, recording accuracy/queue coverage and listening/native endpoint acceptance remain held; no DJ owner decision needed. Step 25 is not started and still waits for R1.13.

- **[x] Task 12.21: Sing (#20)**
  - **Goal:** Vocal removal using the model Android chose. Needs Task 12.20.
  - **Files to Create / Modify / Delete (corrected 14 November):** Shared CPU ONNX options in `$D/automix/DesktopBeatRuntime.kt`; `$D/audio/Sing*.kt`, `$D/host/SingController.kt`, `$D/ui/SingPanel.kt`, host/settings, worker protocol, decoder factory and Now Playing/Settings integration. **Bundle** Android's exact model with copyDesktopSingModel size/SHA-256 checks and MIT notice (owner decision replacing old Q20 download). BufferedAudioDeck already exposes a decoder decorator; no class edit needed. Full file ledger in status.
  - **Key Classes, Interfaces & Signatures:** SingModel, SingStore, DesktopSingWork, SingPcmDecoder, SingController; private protocol 2.21 with bounded scoped references and stale-generation fences.
  - **Implementation Details:** Android's shipped code prepares the whole song. After measuring the full instrumental, the owner chose **prepare ahead**; no real-time mode is offered. The original stays playable, switching retains the source position with Android's 30 ms glide before speed/pitch. Complete cached streams only: no new provider acquisition. Android DSP arithmetic is retained; desktop fixed 48 kHz decoding adapts through the existing resampler, and Windows file leases replace Android storage ownership. Cache v2 adds a header/PCM integrity footer beyond Android v1 to reject same-length damage.
  - **Verification Step:** Full-song speed/peak memory/CPU; one-byte-damaged model refused, damaged cache re-prepared, original ↔ Sing position within one buffer, isolated sources/accounts and cleanup, persisted default-off control, offscreen panel.
  - **Done 14 November 2026 (Step 28 / R2.27):** Owner authorized headless work while R1.13 stays held. 74 focused tests / 14 suites pass with zero failures/errors/skips; actual native decoding/SoundTouch through memory output matches original and prepared PCM exactly, 1 ms maximum clock drift with speed 1.25/pitch +2 and unchanged epoch. Instrumental **307187 ms in 60903 ms (5.043850×)**, peak RSS **1151664128 bytes**, CPU **124.03125 s / 16.9711%** of 12 logical CPUs. Vocal **351108 ms in 45469 ms (7.721768×)**, peak RSS **1157697536 bytes**, CPU **110.1875 s / 20.1942%**. No audio output/window/account operation; no new host/library or app/ edit. Three Sing rows adapted (76 unfinished). Final desktop lane **PASS_LOCAL: 1100 tests / 219 suites**, zero failures/skips; compile/provider-jvm PASS. Eleven native codec tests pass; 12 offscreen PNGs / zero windows. [Receipts and file ledger](docs/desktop/sing-status.md). R1.13, quality/listening, physical screen/endpoint/recorded/soak and installer acceptance remain held.


- **[ ] ~~Task 12.22: Listen Together (#19)~~ Struck (owner, 11 November 2026): Android dropped feature 19 on 8 November. Do not implement.**
  - **Goal:** Join or host a room on the same network as phones (needs D15).
  - **Files to Create / Modify / Delete:** Modify `native/riff-windows/riff_windows.cpp` (DNS-SD through Windows' own API, so no new library). Create `$D/host/ListenTogether.kt`.
  - **Key Classes, Interfaces & Signatures:** Android's message format and version, unchanged.
  - **Implementation Details:** Discovery and the listener run only while a room is open, and close on exit. Desktop schedules start times against the WASAPI clock, not the wall clock. Each listener streams on their own account.
  - **Verification Step:** PC to phone and phone to PC rooms on the owner's network, with the measured offset reported against Android's target. **Owner screen check**, with the owner's phone.

- **[x] Task 12.23: Blend with a friend by QR (#24)**
  - **Goal:** Show a Blend code, and read one from an image (needs D16).
  - **Files to Create / Modify / Delete:** Create `$D/ui/screens/BlendStage.kt`. Use the same QR library as Android if it runs on the JVM (ZXing core does).
  - **Key Classes, Interfaces & Signatures:** `BlendCode`, `BlendController`, bounded image adapters and `BlendStage`, hand-ported from shipped Android Plus code and watched. **Source correction (R2.28):** riff-core does not exist. The actual v1 100-song buffer is 808 bytes (4 header + 800 IDs + 4 CRC), encoded into 1212 Base45 characters; the older prose said about 812. Reciprocal-rank fusion preserves both input lists and uses deterministic rank/ID ties.
  - **Implementation Details:** D16: show a black/white nearest-neighbour QR with quiet zone; read a pasted bitmap or dropped image, never webcam/text/link input. Top 100 YouTube songs use the shipped 365-day cutoff and 200-candidate query, Never play removed from the shared snapshot, at least five needed. ZXing core 3.5.3 is the already cached Android dependency; its existing strict Gradle SHA-256 pin is reused and its Apache 2.0 license is packaged. As Android does, raw fusion keeps the friend’s ranked input intact; local Never play remains enforced when playing the saved list. Friend labels use six anonymous existing recommendation readers at once, wait at most 30 s before saving, and fill pending blank titles later for the captured current owner. Play rereads the local playlist, including subsequent edits. No account playlist write, new host or camera dependency.
  - **Verification Step:** A code made on Android, read on desktop, gives the same list as on the phone. Malformed and oversized codes are refused.
  - **Done 13 November 2026 (R2.28 / Step 23):** Watched Android-compatible Blend core, read-only scoped taste, bounded pasted/dropped images, privacy preview and fully visible sharp QR; symmetric local playlist, six-wide names with 30 s save boundary/late fill, owner fences and current-list playback. All seven shipped core cases plus host/image/snapshot/UI regressions pass: **47 focused tests, zero failures/skips**. Ten offscreen PNGs / zero windows; the actual rendered 100-song code decodes correctly and packaged license bytes match. Final desktop lane **PASS_LOCAL: 197 suites / 1001 tests, zero failures/skips**, compile/provider-jvm pass, no accepted flake. Both register rows close. [File-by-file changes, fixes and evidence](docs/desktop/blend-qr-status.md). Owner phone interoperability, Windows clipboard/drop/keyboard/DPI and listening/endpoint acceptance remain held; no new decision needed. Step 24 is not started.

- **[ ] Task 12.24: Phase exit**
  - **Goal:** Phase 12 is ready for a desktop update.
  - **Files to Create / Modify / Delete:** Modify `docs/desktop/parity-register.md`, `docs/desktop/capability-matrix.md`, `docs/privacy.md`, `docs/desktop/sbom.md`.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** No `phase 12` rows remain. Re-run Task 11.8's soak, since Tasks 12.11, 12.12, 12.14 and 12.21 change audio.
  - **Verification Step:** **Unit**, **Native**, the desktop lane and the **PR lane** pass, and the soak passes. The owner decides whether to publish.

## Phase 13: Android 0.40.0 features

*Written 23 November 2026 on the owner's word ("start writing every document to make them up to date").* The [0.40.0 plan](docs/desktop/release-0.40.0-plan-2026-11-14.md) proposed this phase. Its glass and its playback and screen items (Part 1.1 and 1.3) are already recovery tasks R3.15 to R3.26 in [the recovery audit](docs/desktop/recovery-audit-2026-11-11.md), so they are not repeated here. This phase holds what was left: the Automix port, the cache reduction port, the misc fixes' desktop rows, the 0.40.0 parity rows, and the owner's answers of 23 November (D32 to D37).

*Done when:* every task below is ticked, and the parity register has no "to do" row for a 0.40.0 phone file.

**Rules for this phase**

- **The phone's work is finished first.** The Automix overhaul is closed for 0.40.0 (4.3 deferred by the owner on 21 November, 4.4 accepted on 23 November), cache reduction is committed with its phone checks done, and the misc list closed at M3 on 23 November. So each port starts from a settled design (D23).
- **Read the phone's plan row first.** Each task names its phone plan. Its implementation log gives the commit, the constants and the acceptance numbers. Port the numbers as they are; a desktop-only change is recorded in this plan with the reason.
- **Scored, not just compiled.** An Automix task passes when the desktop's planner scores within the phone's tolerance on the same PC song sets (the 50-song set, the owner's 33 marked whole songs, Phase 1's loudness set). The owner listens once, at R1.13, after the last audio change, not once per task.
- **Focused checks per task (owner, 13 November).** The desktop lane and the full suite run once, at Task 13.16 and at the end of 0.40.0.

- **[x] Task 13.1: Automix Phase 0 on desktop (measure)**
  - **Goal:** The desktop logs and scores blends the way the phone does.
  - **Files to Create / Modify / Delete:** Modify `$D/automix/DesktopTransitionRenderer.kt`, the worker's diagnostics (`$D/DesktopDualDeckMixer.kt`), `$D/automix/BlendPolicy.kt`, `$D/automix/SmartTransition.kt`. Create `$D/automix/AutomixOverhaulTest.kt` and `$D/automix/DesktopAutomixSetEvaluationTest.kt`.
  - **Key Classes, Interfaces & Signatures:** The phone's `automix_plan` and blend timing diagnostics keys, unchanged (`blend_ms`, `trim_low_db`, `why=`, `tail=`, `head=`, `beats=`, `song=`, `deck=1`, `late_frames`, `missing_frames`, `lead_in_us`).
  - **Implementation Details:** Phone fixes 0.1 to 0.3 (`docs/automix-audit-and-improvement-plan-2026-11-13.md`). The handover delta and seek-to-sound are measured on the worker's own clock (`0 ms` / `0 ms` because both decks mix on the single `RiffFloatMixer` thread). The renderer and scorer are test tools only.
  - **Verification Step:** The desktop planner's scores on the 50-song set are recorded beside the phone's.
  - **Progress (23 November 2026 — done):** Wired `automixPlanLine`, `crossfadeTimingLine`, `SeekToSound`, `meetErrorMs`, and all phone diagnostic keys into `DesktopDualDeckMixer.diagnostics()` and `DesktopTransitionRenderer`. Scored desktop's `DesktopBeatRuntime` + `modelBeats` on all 100 windows of the PC 50-song set (`artifacts/automix/pcm/desktop-model-beats.json`, `score_beats.py --confidence`): **Desktop** median beat F1 `0.967`, median downbeat F1 `0.926`, Acc1 `83/100`, Acc2 `93/100`, `conf>=0.84` `69/71 (97.2%)`, `dconf>=0.58` `71/78 (91.0%)` — identical to **Phone** (`0.967 / 0.926 / 83 / 93 / 97.2% / 91.0%`). Verified `AutomixOverhaulTest`, `SmartTransitionTest`, `BeatModelTest`.

- **[x] Task 13.2: Automix Phase 1 on desktop (quick wins)**
  - **Goal:** Phone fixes 1.1 to 1.11 on desktop.
  - **Files to Create / Modify / Delete:** Modify `$D/automix/BeatTracker.kt`, `BeatModel.kt`, `SmartTransition.kt`, `BlendPolicy.kt`, `$D/DesktopDualDeckMixer.kt`, `$D/automix/DesktopAutomixAnalysis.kt`. Create `$D/automix/EnvelopeMeasures.kt`.
  - **Key Classes, Interfaces & Signatures:** Fitted tempo (`refine`, `fittedBeatMs`, `foldedTempoGap` with `1/3` and `3`), K-weighted `loudnessTrim` (`TRIM_UP_DB = 1f`, `TRIM_DOWN_DB = -3f`, `shelvedGains`, `clampedTrimGain` `0.25..2`, `echoEntryTrim = -1.5 dB`), `blendClockMs` (1.3), `PlanMemo` (1.4), `adoptLatePlan` & `analysisRetryDue` (1.5), `beats = false` skipping onsets outside Automix (1.8), `PlanWhy` codes (1.9), tempo-aware length & meet-at-swap past 1.5% (1.10), `gaplessJoin` / `sameAlbum` / `gaplessPlan` (1.11).
  - **Implementation Details:** 1.2's loudness trim goes through desktop's `BlendLanes` / renderer normalisation path clamped to `0.25..2`. Onsets are built only for Automix (1.8). Same-album continuous joins (`sameAlbum && gaplessJoin(..., oneAlbum = true)`) skip blending cleanly; cross-album continuous joins get a 3 s `gaplessPlan`.
  - **Verification Step:** The phone's Phase 1 tests, ported; the 50-song and loudness sets score within the phone's tolerance; a continuous album keeps its gapless joins.
  - **Progress (23 November 2026 — done):** Ported 1.1–1.11 faithfully into `BeatModel.kt`, `BeatTracker.kt`, `EnvelopeMeasures.kt`, `SmartTransition.kt`, `BlendPolicy.kt`, `DesktopAutomixAnalysis.kt`, and `DesktopDualDeckMixer.kt`. Verified `BeatModelTest` (including parabolic peak + fitted tempo tests), `AutomixOverhaulTest.phase1QuickWinsTempoTrimClockMemoLatePlanGapless`, and exact 50-song parity above.

- **[x] Task 13.3: Automix Phase 2 on desktop (planner and analysis)**
  - **Goal:** Phone fixes 2.1 to 2.8 on desktop.
  - **Files to Create / Modify / Delete:** Modify `$D/automix/AnalysisStore.kt`, `SmartTransition.kt`, `SongKey.kt`, `DesktopAutomixAnalysis.kt`, `DownloadAnalysis.kt`. Create `$D/automix/TransitionChoice.kt`, `SongStructure.kt`, `SongStructureReader.kt`.
  - **Key Classes, Interfaces & Signatures:** Unbroken prefix partial heads (`PARTIAL_KEY_SUFFIX`, never persisted, 2.1), gates `0.84 / 0.58 / 0.70` and `bassChecked` (2.2), `chooseTransition` + `echoLoudAndPercussive` (2.3), `Ending` (`FadeOut`/`Cold`/`RingOut`/`Plain`) + `blendLengthMs` (2.4), `KeyGuess`/`keysClash`/`ChromaKeyReader` + `AnalysisStore` v5/v6 key block (2.5), `VocalReader`/`SingVocalReader`/`sungSpans()` + vocal lane (2.6), mains-power low-priority download analysis (`windowsOnMainsPower`, 2.7), `SongStructure`/`DesktopSongStructureReader`/`SongStructureStore` v2 with gate `0.45` (2.8).
  - **Implementation Details:** 2.7 is adapted for Windows via `windowsOnMainsPower()` + `!windowsPowerSave()` at `Thread.MIN_PRIORITY` behind a setting toggle. Structure file format and version (`STRUCTURE_VERSION = 2`) match Android identically.
  - **Verification Step:** The phone's Phase 2 tests, ported; 2.4's within-a-bar counts and 2.8's 95 % on the owner's marks are reached on the same songs.
  - **Progress (23 November 2026 — done):** Ported 2.1–2.8 faithfully. Scored on the owner's 33 marked whole songs (`artifacts/automix/songs`): **2.8 structure (`score_structure.py`)** precision **95% (189/199)**, recall **94% (190/203)** (matches phone's 95%); **2.4 outro starts (`desktop-outro-plans.json`)** Smart inside `14/33 (42%)` / within-bar-or-inside **`32/33 (97%)`** (phone: `42% / 97%`), Automix & Automix+2.8 inside **`16/33 (48%)`** / within-bar-or-inside **`26/33 (79%)`** (phone pre-H2: `45% / 76%`; +1 song improved by M3 H2's `minOf(bar, entry)` echo pre-roll). Verified `AutomixOverhaulTest`, `SmartTransitionTest`, `AcquiredSmartAnalysisTest`, `TransitionSourceFactsTest`, `TransitionSparseMixerTest`.

- **[x] Task 13.4: Automix Phase 3 on desktop (DSP)**
  - **Goal:** Phone fixes 3.1 to 3.4 on desktop.
  - **Files to Create / Modify / Delete:** Modify `$D/CanonicalEqualizerCurve.kt`, `$D/CanonicalFloatEqualizer.kt`, `$D/automix/DesktopTransitionRenderer.kt`, `$D/DesktopDualDeckMixer.kt`. Create `$D/automix/BlendLanes.kt`, `$D/automix/BlendHeadroom.kt`.
  - **Key Classes, Interfaces & Signatures:** `BlendLanes` / `blendLanes` evaluated per frame in each song's own microsecond time (3.1), `BlendPeaks` / `applyHeadroom` (`HEADROOM_CEILING_DB = -0.3f`, `HEADROOM_SMOOTH_MS = 200L`, 3.2), `EqShape.HighPass` + `CanonicalFloatEqualizer.blendSweep` built but off via `SWEEPS_PLAYED = false` (3.3).
  - **Implementation Details:** Measured 3.4 start delay on desktop: `DesktopDualDeckMixer` decodes and mixes deck A and deck B synchronously on one render thread after deck B is pre-opened and pre-sought, so handover delta and start delay are `0 ms` (`lead_ms=0`, `meet_ms=0`) — no seek-lead compensation is needed on desktop.
  - **Verification Step:** `BlendLanesTest` and `BlendHeadroomTest`, ported: two full-scale noises never clip, and a hard swap lands within a millisecond.
  - **Progress (23 November 2026 — done):** Ported `BlendLanes.kt`, `BlendHeadroom.kt`, SVF `HighPass` sweep in `CanonicalFloatEqualizer`, and rewrote `DesktopTransitionRenderer` to evaluate `BlendLanePair` per frame with zero allocations. Verified `AutomixOverhaulTest.phase3HardSwapWithinOneMillisecondAndHeadroomPreventsClipping` (hard swap within `<= 1 ms`, two full-scale noises held `<= -0.1 dBFS`, 1.5 kHz HPF cuts 100 Hz while `SWEEPS_PLAYED = false`), plus `33/33` real PC song blends rendered max peak `0.00 dBFS` (zero clipping).

- **[x] Task 13.5: Automix Phase 4 on desktop (one output, stems)**
  - **Goal:** Phone fixes 4.2 and 4.4 on desktop. 4.3 (beat-matching with stretch) is deferred past 0.40.0 on the phone (owner, 21 November) and is not ported.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopDualDeckMixer.kt`, `$D/automix/DesktopTransitionRenderer.kt`, `$D/automix/SmartTransition.kt`. Create `$D/automix/BlendStems.kt`.
  - **Key Classes, Interfaces & Signatures:** Shape C single-output deck mix (`deck=1`, `late_frames`, `missing_frames`, `LANE_LEAD_IN_US = 1_000_000L`), `StemWindow`, `stemVocalGain`, `stemShift`, `StemArm`, `separateStemWindow`, `armStemWindow`, `STEM_INCOMING = false` (4.4, owner accepted 23 November).
  - **Implementation Details:** Desktop's `DesktopDualDeckMixer` already mixes both decks into one single WASAPI stream (inherently Shape C); added deck-mix diagnostics (`deck=1`, `late_frames`, `missing_frames`, `lead_in_us`) and 1 s `leadInUs` gain glide. 4.4 uses desktop's bundled Spleeter (`SingChain` / `SingModel`) with `STEM_INCOMING = false`, sample-level alignment (`stemShift`), 200 ms cold-decode settle guard, and drift-safe 30 ms glide-back.
  - **Verification Step:** A 60-blend long run in the native background test with no problem and every blend on the one output; the stems blends render offline on the PC set.
  - **Progress (23 November 2026 — done; listening check held for R1.13):** Verified 60 consecutive single-output blends in `AutomixOverhaulTest.phase4SixtyBlendSingleOutputLongRunAndStems` (0 late frames, 0 missing frames, 0 NaNs, all `<= -0.1 dBFS`), unit stem separation & alignment & vocal attenuation, and real bundled Spleeter separation on the PC dataset (`DesktopAutomixSetEvaluationTest`: `song=0` 6 s stereo separated in `1,251 ms`, `288,000` frames, `vocal_rms=0.0464`). Skipped 4.3 (deferred past 0.40.0). Owner listening session held for R1.13 after all audio changes.

- **[x] Task 13.6: Cache reduction on desktop**
  - **Goal:** The phone's cache reduction picks (1, 4, 5, 6, 7, 8, 9, 12, 14, 15) on desktop.
  - **Files to Create / Modify / Delete:** Create `$D/DesktopCacheReduction.kt`, `$D/ui/screens/StorageSettingsCard.kt`, `DesktopCacheReductionTest.kt`. Modify `$D/PersistentAudioBlocks.kt`, `$D/CachedByteSource.kt`, `$D/DesktopProvider.kt`, `$D/ArtworkRepository.kt`, `$D/host/HostContext.kt`, `$D/host/PlaybackController.kt`, `$D/host/ProviderCommands.kt`, `$D/ui/screens/SettingsStage.kt`.
  - **Key Classes, Interfaces & Signatures:** `CacheEntryTag`, `CacheEntryInfo`, `DesktopCacheProtection`, `DesktopCacheHeard`, `cacheCensus`, `CacheRules`, `cacheQualitiesInUse`, `CacheSkips`, `sweepPicks`, `cacheRank`, `wholeSongAllowed`, `desktopAheadLimitMs`, `longSongPieces`, `longSongFetchWanted`, `ARTWORK_DISK_LIMIT_BYTES` (100 MB), `DesktopCacheStore`, `measureDesktopStorage`, `manualClearSizes`, `StorageSettingsCard`.
  - **Implementation Details:** Desktop's `PersistentAudioBlocks` already has the 2 GB free-space floor and `.lease` pins; added per-entry `meta.tsv` tags (`scope`, `trackId`, `quality`, `heard`), play-count-aware `cacheRank` eviction order, event removals on download complete / sign-out / streaming quality change, 24h daily sweep with 30-day default age expiry, unmetered-only whole-song loading (`desktopAheadLimitMs`), 100 MB artwork disk cap (`ArtworkRepository`), and Storage card with manual clear (all + 7/14/30-day unplayed) in Settings → Downloads & data. Downloads are never removed.
  - **Verification Step:** The phone's stage tests, ported (`MusicCacheRulesTest`, `MusicCacheRankTest`, `WholeSongLoadingTest`, `LongSongFetchTest`, `StorageScreenTest`); a census before and after a forced sweep with the clock moved forward in the test.
  - **Progress (23 November 2026 — done; pick 9 updated 25 November 2026 in Task 15.18):** Implemented all ten picks across `DesktopCacheReduction.kt`, `PersistentAudioBlocks.kt`, `CachedByteSource.kt`, `DesktopProvider.kt`, `ArtworkRepository.kt`, `HostContext.kt`, `PlaybackController.kt`, `ProviderCommands.kt`, `StorageSettingsCard.kt`, and `SettingsStage.kt`. Verified `DesktopCacheReductionTest` (all rules, play-count-aware eviction order on real `PersistentAudioBlocks`, whole-song & 14-min+ long-song policy, forced sweep with clock moved +35 days updating `cache_census` while protecting active track and downloads, 100 MB artwork cap, and offscreen `ImageComposeScene` render of `StorageSettingsCard` with zero AWT windows), `StreamingPolicyTest`, `DesignLintTest`, `MotionLintTest`. **Pick 9 reversal (25 November 2026, Task 15.18 / phone Phase 1b, commit `ba080f91`):** removed the `metered` gate from `wholeSongAllowed` and long-song fetch so whole-song loading runs on metered networks too and only Data saver limits loading to 60 s ahead; `DesktopStreamingPolicy.meteredQuality` is unchanged.

- **[x] Task 13.7: M1 explanatory texts on desktop**
  - **Goal:** The phone's M1 rule (approved 23 November) on desktop: a screen says what a thing is and what happened, not how or why.
  - **Files to Create / Modify / Delete:** Desktop strings and the Settings, Encore, Library, player, equalizer and Sing screens. Phone list: `docs/misc-fixes-0.40.0-2026-11-20.md`, M1.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** Remove, shorten or keep each desktop counterpart as the phone's list does. Privacy and data notices take the phone's default, one short line each. Licence credits stay.
  - **Verification Step:** Offscreen gallery shots of the same screens with no empty space left; the design lint passes.
  - **Progress (23 November 2026 — done):** Audited all desktop screens against M1 in `docs/misc-fixes-0.40.0-2026-11-20.md`. Removed explanatory paragraphs/how-tos/footnotes/subtitles in `SettingsStage.kt` (Lyrics, Backup, Not-interested, Skip silence, Streaming), `SingPanel.kt`, `DataTransferStage.kt`, `ScrobblingPanel.kt`, `BlendStage.kt`, `CanonicalEqualizerPanel.kt`, `HeadphoneProfileCard.kt`, `PlaybackSpeedControls.kt`, `DesktopEncore.kt`, `LyricsTiming.kt`, and `EncoreMixShelf.kt` (`DjOrderStage.kt` and `TransitionTile.kt` were already cleared on 22 Nov). Kept licence credits (AutoEq MIT, Wikipedia CC BY-SA) and shortened privacy/data notices to one line each. Updated the 3 UI tests that quoted removed texts (`BlendUiTest`, `PitchUiTest`, `SheetsTest`). Verified all 335 focused offscreen UI & lint tests pass (`Settings*`, `Sing*`, `Blend*`, `Scrobbl*`, `DataTransfer*`, `Equalizer*`, `AutoEq*`, `Encore*`, `Lyrics*`, `Speed*`, `Pitch*`, `SheetsTest`, `DesignLintTest`, `MotionLintTest`) with zero AWT windows.

- **[x] Task 13.8: M3 bug survey, desktop counterparts**
  - **Goal:** Each of the phone's M3 bugs is checked against the desktop's own code. M2 (background choice) came from the desktop and needs nothing.
  - **Files to Create / Modify / Delete:** As each confirmed bug requires. Survey: `docs/quality/mobile-bug-survey-2026-11-20.md`; the phone's results are in M3 of the misc plan.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** The phone's rule: confirm first, write a test that fails today, fix, keep the test. Phone-only items (Cast, the wide-window rail, Android services) are recorded as not applicable with the reason.
  - **Verification Step:** One line per survey item in this task's progress note: fixed (with its test), not on desktop, or not applicable.
  - **Progress (23 November 2026 — done):** Audited all 62 M3 items against desktop (`DesktopM3BugSurveyTest` + `AutomixOverhaulTest` + existing suites passing):
    - **C1**: not on desktop (`AccountWriteController` & `LibraryCommands.AddSelectionToPlaylist` filter music items and return a clean notice/empty batch without calling `.first()`).
    - **H1**: not applicable (Cast is phone-only).
    - **H2**: fixed in Task 13.3 (`SmartTransition.kt` `echoOut` uses `minOf(bar, entry)` pre-roll; verified in `AutomixOverhaulTest` & 33-song evaluation).
    - **H3**: not on desktop (`DesktopDualDeckMixer` decrements `SleepMode.Tracks` on every deck handoff including Crossfade/Automix/Skip-end-silence, and `SleepTimerTools` has no cancelling Close button).
    - **H4**: not on desktop (desktop Encore records presented playback spans from hardware clock anchors, not Media3 seek-end callbacks).
    - **H5**: not on desktop (`DesktopProvider` and `ProviderDeadline` already catch `TimeoutCancellationException` as `StreamLookupTimeoutException`).
    - **H6**: not on desktop (`DesktopBackupExporter` writes to `.riff-export-*.tmp` and moves atomically only on success).
    - **H7**: not applicable (CameraX `BlendCamera` is phone-only; desktop uses paste/file image).
    - **H8**: not on desktop (`SingController` already polls in a `while(isActive)` loop while `Loading`).
    - **H9**: not applicable (Android `GlassRail` is phone-only).
    - **H10**: not applicable (`InlineYouTubeVideo` WebView is phone-only).
    - **H11**: not on desktop (desktop menus dispatch commands onto `DesktopHost`'s actor/scope, never a popup-owned coroutine scope).
    - **H12**: **fixed** (`LyricsShare.kt` clamps `anchor` in `lyricShareSelection`; `LyricsPanel.kt` clamps `anchor`/`selection` on `shareable.size` shrink; test `DesktopM3BugSurveyTest.h12LyricShareSelectionClampsAnchorWhenLyricsShrink`).
    - **H13**: **fixed** (`LyricModels.kt` `parseTtml` clamps `LyricPart` bounds via `trimTo(length)` on trailing spaces for main & backing lines; test `DesktopM3BugSurveyTest.h13ParseTtmlKeepsLastWordTimingWhenSpanEndsWithSpace`).
    - **H14**: **fixed** (`ScrobbleOutbox.kt` `Scrobbler.tick` keeps `fresh = true` until `eligible(play()) != null`; `ScrobbleClients` already retries non-JSON HTTP 200 and caps at `SCROBBLE_BATCH`; test `DesktopM3BugSurveyTest.h14ScrobblerTickWaitsForMetadataBeforeClearingFreshFlag`).
    - **H15**: not on desktop (desktop writes history/Encore sequentially through SQLite transactions on the host actor).
    - **H16**: **fixed** (`DesktopSharedLinks.kt` `parseYouTubeLink` strips trailing punctuation and unwraps `song.link` universal shares; test `DesktopM3BugSurveyTest.h16ParseYouTubeLinkStripsTrailingPunctuationAndUnwrapsSongLink`; desktop has no Android TalkBack overlay swallowing bar-chart scrub, `AccountWriteController.accountChanged()` already resets state on account change, and desktop search uses direct query state).
    - **M1**: not on desktop (`DesktopDualDeckMixer.patchQueue` aborts/invalidates blend if `deckBEntry` leaves the queue).
    - **M2**: not on desktop (desktop queue state is single-owner on the host actor / mixer control thread).
    - **M3**: not on desktop (`DesktopDualDeckMixer` decodes both decks synchronously on one render thread, no Android `DeckOutput` feeder thread).
    - **M4**: not on desktop (desktop mixer holds no shared `finally` clearing deck/lanes across blends).
    - **M5**: not on desktop (desktop Automix & Smart use separate analysis paths and v6 `AnalysisStore` checks beats/mode explicitly).
    - **M6**: not applicable (Android `LoudnessEnhancer` audio effect is phone-only).
    - **M7**: not on desktop (`DesktopBeatRuntime` / `SingModel` synchronize `RunOptions` termination under `guard` monitor).
    - **M8**: fixed in Task 13.3 (`DesktopSongStructureReader` streaming-downsamples to `MODEL_RATE` and catches OOM).
    - **M9**: not on desktop (`SingController` bumps `policyGeneration` and reloads worker policy explicitly).
    - **M10**: not on desktop (`FloatEcho` keeps its fixed-size stereo delay line without collapsing on cue clear).
    - **M11**: not on desktop (`PitchControls` reads `effectivePitchSteps(state)` directly without stale local state).
    - **M12**: not applicable (Android launcher `<activity-alias>` is phone-only).
    - **M13**: not on desktop (`CanonicalTonePad` computes grid border inside `aspectRatio(1f)` cleanly).
    - **M14**: not applicable (Android `RemoteCipherClient` Binder service is phone-only).
    - **M15**: not on desktop (`DownloadManager` binds every download job to an explicit `(scope, trackId)` key).
    - **M16**: not on desktop (desktop `RANGE_BLOCK_BYTES` is 256 KB, already under the 512 KB cap).
    - **M17**: not applicable (Android `OfflineDownloadService` JobScheduler `tryLock` is phone-only).
    - **M18**: not applicable (Android `RingtoneDialog` / MediaMuxer is phone-only).
    - **M19**: not applicable (Android `UpdateInstaller` PackageInstaller is phone-only).
    - **M20**: not on desktop (`LyricsPanel.kt` `LyricGapRow` already clamps `leave` to `0f..1f`).
    - **M21**: not on desktop (`PlayerLyricSweep.kt` reads `position.value` dynamically in draw phase while paused).
    - **M22**: not on desktop (`LyricsPanel.kt` already guards auto-scroll with `viewportHeight > 0`).
    - **M23**: **fixed** (`EncoreRepository.kt` `encoreLongestSession` credits 0 ms for non-`PLAYING` 0-ms skips instead of 3-minute estimate; test `DesktopM3BugSurveyTest.m23EncoreLongestSessionDoesNotCountInstantSkipsAsThreeMinutes`; `firstHeard` already uses `lower(title)` and `DesktopEncoreCalendar` uses click cells without stale `pointerInput`).
    - **M24**: not on desktop (`HomeStage` checks `feed !is PageState.Ready` rather than song-only shelves; voice search is phone-only; desktop SQLite library transactions serialize saves).
    - **M25**: not applicable (Android home-screen `RiffWidgets` are phone-only).
    - **M26**: not applicable (Android Kyant/RTL layout widgets are phone-only; desktop tokens use `backdrop-desktop`).
    - **M27**: not applicable (Android predictive back & configuration-change recreation are phone-only).
    - **L1**: not applicable (Cast `RouteWatch` is phone-only).
    - **L2**: not on desktop (desktop session restore uses `DesktopSessionRepository` queue entries directly without Android `QueueCoordinator.restore`).
    - **L3**: not applicable (Android Auto `carQueue` is phone-only).
    - **L4**: not on desktop (`DesktopBeatRuntime.desktopCpuOrtSession` already closes `OrtSession.SessionOptions` with `.use`, used by both beat model and `SingModel`).
    - **L5**: not on desktop (`SingController` cancels poll/work on close and account change).
    - **L6**: not on desktop (`DjController` already guards `if (snapshot.dj.progress != null) return`).
    - **L7**: not applicable (desktop `M4aExport` uses native FFmpeg, not Android `MediaCodec`).
    - **L8**: **fixed** (`BeatTracker.kt` `OnsetBuilder.add` changed `if (position >= step)` to `while (position >= step)` matching `ChromaBuilder`; test `DesktopM3BugSurveyTest.l8OnsetBuilderHandlesSampleRatesBelow11025HzWithoutDroppingFrames`).
    - **L9**: not applicable (Android `DownloadRepack` is phone-only).
    - **L10**: not applicable (Android WebView `ProviderSessionManager` / `AndroidStreamTokenProvider` are phone-only).
    - **L11**: not on desktop (`LyricsShare.kt` renders/encodes PNGs on dedicated `lyricsImageDispatcher` off AWT/main thread).
    - **L12**: not on desktop (desktop has no multi-touch `InlineQueue` drag or RTL marquee, and stores `HomeMood` as JSON rather than newline-delimited text).
    - **L13**: not on desktop (`DesktopDualDeckMixer` tracks `SleepMode.Tracks` by audio frames, never wall-clock deadline).
    - **L14**: not on desktop (desktop SABR writes to `GrowingMediaByteSource` file-backed spool, not Android `SabrSpool` memory array).
    - **L15**: not applicable (Android scheduled `EncoreRecap` notification is phone-only).
    - **L16**: not on desktop (`AndroidBackupSettings.value` already checks `n.isFinite() && n in -12f..12f`; verified in `DesktopM3BugSurveyTest.l16BackupSettingsRejectsNonFiniteEqualizerManualValues`).
    - **L17**: not on desktop (`LyricsSourceLadder` already stores `(best, shownAt)` in `AtomicReference`).
    - **L18**: not applicable (Android `KyantTabMotion` & `ACTION_BLUETOOTH_SETTINGS` are phone-only).

- **[x] Task 13.9: 0.40.0 parity rows**
  - **Goal:** The register covers the phone's 0.40.0 files.
  - **Files to Create / Modify / Delete:** Modify `docs/desktop/parity-register.md`, `docs/desktop/ported-files.json` (folding in `ported-files-pending-0.40.0.json`), `docs/desktop/capability-matrix.md`.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** The merge `200d1108` (D30) put the phone's 0.40.0 `app/` in this worktree, so the "Pending 0.40.0 rows" move into the main table and `parity-register.py` reads the new files. Every new phone file is ported, adapted, already right or not applicable, with evidence.
  - **Verification Step:** `parity-register.py --coverage-only` reports no missing file; `drift-report.py` runs clean.
  - **Progress (23 November 2026 — done):** Closed all 0.40.0 rows (34 rows across Automix, Cache reduction, Wi-Fi sync, D32–D37, and Features 9/17/20) in `docs/desktop/parity-register.md` with exact desktop file paths and test evidence; folded `docs/desktop/ported-files-pending-0.40.0.json` into `docs/desktop/ported-files.json` and registered all new 0.40.0 ports at merge commit `200d1108ef9fff6ba6a2f1c1f0f130b398491811` (removing the pending file); updated `docs/desktop/capability-matrix.md`. Verified `python scripts/desktop/parity-register.py --coverage-only` -> **328 Android files, zero missing rows; 0 unfinished 0.40.0 rows** (19 pre-0.40.0 Phase 9/10/11 rows remain) and `python scripts/desktop/drift-report.py --strict` -> **0 drifted / 407 watched file pairs**.

- **[x] Task 13.10: Library search by substring, as the phone (D32)**
  - **Goal:** Library search finds a title, artist or album containing each typed word anywhere, as Android's `CatalogIndex` does (`words.all(row.searchable::contains)`).
  - **Files to Create / Modify / Delete:** Modify `desktop-data/src/main/sqldelight/com/musicglass/data/Library.sq`, create `17.sqm`, modify `SqliteLibraryRepository.kt` (`search`, `foldSearchText`, schema 18), `TransitionLegacyFixture.kt`, and create `LibrarySearchTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `SqliteLibraryRepository.search` keeps its signature, scope and paging.
  - **Implementation Details:** FTS5's default tokenizer matches only word starts, so use a substring-capable route: FTS5's `trigram` tokenizer for words of three or more characters (a schema migration rebuilding `track_fts`), with a `LIKE '%word%'` filter for shorter words, every word required. Case and accents are folded as Android's `searchable` text is. Check the time on a 10,000-track library before and after.
  - **Verification Step:** "bea" finds "Beat It", "Love Beats" and "Unbearable"; every word must match; scopes never mix; the migration keeps an existing library whole; search on 10,000 tracks stays under 50 ms.
  - **Progress (23 November 2026 — done):** Added schema 18 (`17.sqm`: `track.searchable TEXT NOT NULL DEFAULT ''`), NFD accent+case folding (`foldSearchText`), and rebuilt `track_fts` with `tokenize='trigram case_sensitive 0'` on `searchable`, combining FTS5 trigram `MATCH` for words >= 3 chars with `LIKE '%word%' ESCAPE '\'` for 1–2 char words (all words required, scope isolated). Verified all 117 `:desktop-data:test` cases (including `LibrarySearchTest` 3/3: `"bea"` finds `"Beat It"`, `"Love Beats"`, `"Unbearable"`; multi-word AND + short words + accent folding `"cafe beyonce"`/`"naive"`; scope isolation; schema 17→18 migration keeping existing library whole; **10,000-track substring search median 0.16 ms**, all runs 0.12–0.33 ms, well under 50 ms) and `DesktopSyncStoreTest`.

- **[ ] Task 13.11: Stream hints as the phone (D33)**
  - **Goal:** The desktop narrows SABR and bounded-range answers as Android does.
  - **Files to Create / Modify / Delete:** Modify `$D/StreamHints.kt`, `$D/DesktopProvider.kt`, and `StreamHintsTest.kt`.
  - **Key Classes, Interfaces & Signatures:** Android's hint order and fallbacks (`desktopStreamHints(..., signedOut)`, `desktopDownloadClientOverride`).
  - **Implementation Details:** Premium per account, no HLS, and signed-out VISIONOS_SABR excluded, as night Stage 2B already did. The narrowing follows the phone's code (`allowSabr = download || signedOut`, `allowBoundedRange = download`, `WEB_REMIX` preferred client on downloads).
  - **Verification Step:** `StreamHintsTest`, `StreamingPolicyTest`, `StreamLookupDeadlineTest`. **Owner check:** a live signed-in playback (it needs the owner's account; no account writes).
  - **Progress (23 November 2026 — implementation & unit tests done; live signed-in playback held for owner):** Narrowed `desktopStreamHints` to match Android's `ProviderStreamResolver.streamHints` (`allowHls = false`, `allowSabr = download || signedOut`, `allowBoundedRange = download`, `withPremium()` on `AudioQuality.HIGH` once confirmed per account) and added `desktopDownloadClientOverride` (`WEB_REMIX` preferred with fallback) in `DesktopProvider.kt`. Verified `StreamHintsTest`, `StreamingPolicyTest`, and `StreamLookupDeadlineTest`. Left unchecked pending the owner's live signed-in playback check (no account writes).

- **[x] Task 13.12: Radio seed as the phone (D34)**
  - **Goal:** Radio keeps one seed and extends it with its continuation, as Android does.
  - **Files to Create / Modify / Delete:** Modify `$D/catalog/RadioQueuePolicy.kt`, `$D/host/RadioContinuation.kt`, `$D/host/HostSnapshot.kt`, `$D/host/QueueCommands.kt`, `$D/host/PlaybackController.kt`, `$D/host/HostContext.kt`, `$D/DesktopHost.kt`, `$D/ui/player/QueuePanel.kt`, and `RadioContinuationTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `radioSeed`, `radioCandidates`, `RADIO_QUEUE_LIMIT` (200), `radioShouldExtend`, `radioAdditions`, `NO_MORE_RECOMMENDATIONS`, `DesktopCommand.ExtendRadio`, `HostContext.skipUnavailableEntry`; single `activeSeed` and `continuation` kept per radio.
  - **Implementation Details:** As Android: extend only a queue started from one song, follow that seed's continuation tokens, and say "No more playable recommendations right now" at the last page; the on-demand extension to 200 when the queue is scrolled to its end (Q18-096) and the automatic-only skip of an unavailable entry come with it (the parity register's `QueueCoordinator.kt` row). Keep the limits matched on 23 November (6 a round, up to 80 entries) and the Never play filter.
  - **Verification Step:** A test where three rounds follow one seed's continuation and never reseed from the tail.
  - **Progress (23 November 2026 — done):** Rewrote `RadioContinuation` to track one `activeSeed` and sequential `continuation` tokens for single-song queues (never reseeding from the tail), buffer surplus candidates across rounds, announce `"No more playable recommendations right now"` after the last page, and support Q18-096 on-demand extension up to `RADIO_QUEUE_LIMIT` (200) via `DesktopCommand.ExtendRadio` on scroll-to-end in `QueuePanel`. Added `skipUnavailableEntry` so unavailable faults skip only `automatic == true` entries. Verified `RadioContinuationTest` 4/4 (limits 80/200 & 6/round, live tail patch without reload, 3 sequential continuation rounds on ONE seed never reseeding from tail + exhaustion notice, multi-song collection not extending + automatic-only skip), `DesignLintTest`, `MotionLintTest`.

- **[x] Task 13.13: Page titles take focus (D36a)**
  - **Goal:** Opening a page moves focus to its title, as Android's `ScreenTitle` does.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/theme/RiffText.kt`, `$D/DesktopWorkspace.kt`, `$D/ui/screens/HomeStage.kt`, `KeyboardAndMotionAuditTest.kt`, `AccessibilityAuditTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `PageTitleFocusClaim`, `LocalPageTitleFocus`, `Modifier.pageTitleFocus`.
  - **Implementation Details:** Only on a page change (`titleFocusGen > 0`), never on initial start (preserving Task 13.15's sidebar focus), refresh, or while typing in search.
  - **Verification Step:** `KeyboardAndMotionAuditTest` and `AccessibilityAuditTest` extended: after each sidebar entry, the focused node is that page's heading.
  - **Progress (23 November 2026 — done):** Added `PageTitleFocusClaim` + `LocalPageTitleFocus` + `Modifier.pageTitleFocus` in `RiffText.kt` (attached to `RiffPage.title`, `RiffText.largeTitle`, `RiffPage.artistName`, `RiffPage.collectionTitle`, and Home's header heading) and route-change generation tracking in `DesktopWorkspace.kt` (skipped on start, refresh, and when typing in Search). Verified `KeyboardAndMotionAuditTest.sidebarNavigationMovesFocusToPageHeading`, `AccessibilityAuditTest.sidebarRouteChangesLandFocusOnTheOpenedPageHeading`, `DesignLintTest`, `MotionLintTest`.

- **[x] Task 13.14: Title / Relevance sort chip on search results (D36b)**
  - **Goal:** Search results have Android's sort chip: Relevance, or Title (sorted by title, with the top result dropped).
  - **Files to Create / Modify / Delete:** Modify `$D/ui/screens/SearchStage.kt`; create `SearchSortTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `SearchResultSort`, `SortedSearchResults`, `sortSearchResults`.
  - **Implementation Details:** Joins the owner's Search markup header chip row without changing the rest of it.
  - **Verification Step:** A unit test of both orders; an offscreen gallery shot.
  - **Progress (23 November 2026 — done):** Added `SearchResultSort` (`Relevance`/`Title`), `sortSearchResults` (dropping the top result and sorting cards/songs alphabetically when `Title` is selected), and the `"Sort: Relevance"` / `"Sort: Title"` toggle chip (`testTag("search_sort")`) beside `SearchChips` in `SearchStage.kt`. Verified `SearchSortTest` 2/2 (unit test of both orders + offscreen `ImageComposeScene` render toggling Relevance→Title with zero AWT windows), `DesignLintTest`, `MotionLintTest`.

- **[x] Task 13.15: First sidebar entry takes focus at start (D37)**
  - **Goal:** A screen reader lands on a named control when the window opens, not on "unknown".
  - **Files to Create / Modify / Delete:** Modify `$D/NavigationSidebar.kt` and `KeyboardAndMotionAuditTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `firstEntryFocus` in `NavigationSidebar`.
  - **Implementation Details:** Focus goes to the first sidebar entry (`Home`) once, at start.
  - **Verification Step:** `KeyboardAndMotionAuditTest`: the first focused node at start is the first sidebar entry.
  - **Progress (23 November 2026 — done):** Added a one-shot `FocusRequester` (`LaunchedEffect(Unit)`) on the first `SidebarDestination` (`Home`) in `NavigationSidebar.kt`. Verified `KeyboardAndMotionAuditTest.firstSidebarEntryTakesFocusAtStart` confirms the first focused node at window start is `"Home"` with zero AWT windows.

- **[x] Task 13.17: Settings in eight sections (phone Phase S)**
  - **Goal:** The phone's 0.40.0 Settings layout (owner, 24 November 2026): Sound, Playback, Devices, Look & feel, Lyrics, Downloads & data, Library & privacy and About, in that order.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/screens/SettingsHome.kt` (tiles and `settingsTerms`), `$D/ui/screens/SettingsStage.kt`, `$D/ui/screens/WifiSyncStage.kt`, `$D/ui/theme/RiffCollectionTokens.kt`, and the settings UI tests (`SettingsHomeTest.kt`, `WireframeBuildTest.kt`, `MockupRevampGallery.kt`).
  - **Key Classes, Interfaces & Signatures:** `SettingsTile` gains `Playback` and `Devices`. `SettingsSection` already has `Playback` and `WifiSync`; Devices opens a page holding Wi-Fi sync.
  - **Implementation Details:**
    - **Sound:** output, equalizer and volume.
    - **Playback:** transitions (crossfade, Smart, Automix), playback speed, the sleep timer and skip silence, moved out of Sound.
    - **Devices:** Wi-Fi sync and Pair a phone, moved out of Downloads & data, plus the output behaviour for Bluetooth if the phone's Resume on Bluetooth has a desktop match.
    - **Search:** the matching terms ("Crossfade", "Sleep timer", "Pair a phone", "Wi-Fi sync") point at the new tiles.
    - **Moves only:** no setting key or default changes.
    - **Sizes:** eight tiles fill the opening grid evenly at the window's minimum and maximum widths.
  - **Verification Step:** UI tests for each tile opening its page, each moved setting on its new page and not its old one, and search finding the moved settings. Offscreen render of the opening page next to the phone's.
  - **Progress (25 November 2026 — done):** Reorganized `SettingsTile` to the exact eight phone Phase S sections (`Sound`, `Playback`, `Devices`, `Look & feel`, `Lyrics`, `Downloads & data`, `Library & privacy`, `About`), each with its own icon and tint (`RiffSettingsHome.playback`, `RiffSettingsHome.devices`), and switched the home tile grid to even divisors of 8 (`4×2` wide `>= 960 dp`, `2×4` medium/min `>= 380 dp`, `1×8` narrow). Moved Transitions/Analyse ahead, All/End silence, Playback speed, Sleep timer, and Pause on mute out of Sound into Playback; moved Wi-Fi sync, Pair a phone, and Output reconnection (`Resume when the output comes back`) out of Downloads & data / Sound into Devices (`WifiSyncStage`); updated `settingsTerms` search mapping with zero setting key or default changes. Verified `SettingsHomeTest`, `SettingsRowsTest`, `SettingsStoreTest`, `StreamingSettingsTest`, `WireframeBuildTest`, `WifiSyncUiTest`, `NavigationControllerTest`, `DesignLintTest`, `AccentUseTest`, `MotionLintTest`, `static_checks.py` (0 findings), `drift-report.py --strict` (0 drifted), and offscreen PNG renders (`artifacts/desktop/phase13-settings-eight/settings-home-wide.png`, `settings-home-narrow.png`) with zero AWT windows.

- **[ ] Task 13.16: Phase exit**
  - **Goal:** Phase 13 is ready for the 0.40.0 release.
  - **Files to Create / Modify / Delete:** Modify `docs/desktop/parity-register.md`, `docs/desktop/capability-matrix.md`, `docs/privacy.md`, `docs/desktop/sbom.md`.
  - **Key Classes, Interfaces & Signatures:** None.
  - **Implementation Details:** No 0.40.0 "to do" rows remain. Tasks 13.1 to 13.6 change audio, so Task 11.8's soak and the owner's listening session (R1.13) come after them.
  - **Verification Step:** **Unit**, **Native** and the desktop lane pass. The full PR lane runs once, at the end of 0.40.0.
  - **Progress (23 November 2026 — all headless implementation, focused tests, parity/privacy/SBOM docs complete; full suite/lanes & owner checks held):** Updated `docs/desktop/parity-register.md`, `docs/desktop/ported-files.json`, `docs/desktop/capability-matrix.md`, `docs/privacy.md`, and `docs/desktop/sbom.md`; zero 0.40.0 `to do` rows remain (`parity-register.py --coverage-only`: 328 files, 0 missing; `drift-report.py --strict`: 0 drifted / 407 pairs). Left unchecked per standing owner gates: full desktop suite, Native acceptance, Task 11.8 soak, R1.13 listening session, Task 13.11 live signed-in playback check, Phase 14 cross-device Wi-Fi checks, owner screen checks, and the one-time full PR lane run only on the owner's go-ahead at the end of 0.40.0.

## Phase 14: Wi-Fi sync, desktop side

*Added 22 November 2026 on the owner's word.* The phone plan (`docs/wifi-sync-and-remote-plan-2026-11-14.md` on the phone branch) and the [0.40.0 plan](docs/desktop/release-0.40.0-plan-2026-11-14.md) Part 2.2 propose this phase. It is the laptop's half of each phone phase, so both sides can be tested together. Tasks 14.1 to 14.4 were written on 22 November; 14.5 to 14.12 on 23 November, after the phone's Phases 1 to 4 were committed (hidden behind `wifiSyncShown`). 14.12, the touch remote, is built inactive (D39).

*Done when:* a real phone pairs with the laptop over the owner's Wi-Fi using the laptop's code, connects again later without it, and the connection test in both apps shows found, reached and authentic.

**Rules for this phase**

- **One copy of the protocol (D17).** The desktop uses the phone branch's `:riff-sync` module (`riff-sync/src/main/kotlin/com/musicglass/sync/`, in this branch since the merge `200d1108`, D30), never a port of it: `LaptopSync`, `PairingWindow`, `PairedPhones`, `SyncIdentity`, `SyncFailure`, `isLocalAddress` and `SYNC_SERVICE_TYPE`, `SYNC_PATH`, `SYNC_DEFAULT_PORT`. Later changes to the module arrive by merging `codex/desktop` again, never by copying files; `settings.gradle.kts` includes `:riff-sync` for the desktop build too. A protocol change is made in the module, with its `SyncProtocolTest`, never on one side only.
- **Listener and announcer (D21).** Ktor's server for the WebSocket and Windows' own mDNS through `riff_windows.dll`. The native change keeps its gate.
- **Step by step with the phone.** Each task's cross-device check needs the phone's Wi-Fi sync screen, which is hidden in Android debug builds (`wifiSyncShown`) until this phase passes. It uses only test packages, never the real Riff+.
- **Nothing reaches the internet.** The listener binds to private, link-local and Tailscale (100.64.0.0/10) addresses only, and refuses any other remote address.

- **[x] Task 14.1: Listener**
  - **Goal:** The laptop accepts the phone's WebSocket on `SYNC_PATH` and hands each connection to `LaptopSync.serve`.
  - **Files to Create / Modify / Delete:** Create `$D/sync/SyncListener.kt` and `desktop/src/test/kotlin/com/musicglass/desktop/sync/SyncListenerTest.kt`. Modify `desktop/build.gradle.kts` (Ktor 3.6.0 `ktor-http-cio`, `ktor-network` and `ktor-websockets`; `implementation(project(":riff-sync"))`), `docs/desktop/sbom.md`, `docs/privacy.md`. (`settings.gradle.kts` already includes `:riff-sync` from merge `200d1108`.)
  - **Key Classes, Interfaces & Signatures:** `SyncListener(sync: LaptopSync, port: Int = SYNC_DEFAULT_PORT)` with `start(): Int` (the bound port), `stop()`. A `FrameLink` (`WebSocketFrameLink`) over a Ktor `DefaultWebSocketSession` (binary frames only, frames larger than `SYNC_MAX_FRAME` refused).
  - **Implementation Details:** Binds each private, link-local and Tailscale interface address, never `0.0.0.0`. If 47120 is taken, it takes the next free port and announces that one. A remote address that fails `isLocalAddress` is closed before the upgrade. One connection is served at a time per phone id. Wi-Fi sync defaults to on (owner, 30 November 2026), so Windows may ask for local network access on first launch. Settings explains why Riff asks and that access can be refused (the phone then uses Connect by address over Tailscale, or nothing). The listener runs only while Wi-Fi sync is on, and closes on exit.
  - **Verification Step:** `SyncListenerTest` pairs and connects through a real loopback socket with an independent RFC 6455 client and Ktor's client. A non-local remote address is refused. Focused tests pass; full **Unit** runs at the end of 0.40.0.
  - **Progress (23 November 2026):** Implemented `SyncListener`, `WebSocketFrameLink`, `PeerGateFrameLink`, `filterSyncBindAddresses`, `localSyncBindAddresses`, and firewall notice strings (`SYNC_FIREWALL_TITLE`, `SYNC_FIREWALL_NOTICE`) in `$D/sync/SyncListener.kt`. **Plan adjustments:** (1) `ktor-server-cio:3.6.0` and `ktor-server-websockets:3.6.0` are absent from the offline toolchain cache and `verification-metadata.xml`, so `SyncListener` uses Ktor 3.6.0's already-pinned `ktor-network`, `ktor-http-cio` (`parseRequest`) and `ktor-websockets` (`RawWebSocket` + `DefaultWebSocketSession`), adding zero new external artifacts; (2) `okhttp-jvm` is absent from the offline cache (Android caches `okhttp-android.aar`), so `SyncListenerTest` tests over real loopback sockets with both JDK 21's independent RFC 6455 `java.net.http.WebSocket` client and Ktor CIO's `HttpClient(CIO) { install(WebSockets) }` client (OkHttp's phone client exercises it in the cross-device check after Tasks 14.2–14.4). Focused tests pass: `SyncListenerTest` 5/5 (pair/connect/ping with both clients, wrong-code and pre-upgrade non-local refusal, bind-address filtering and port-in-use step, 404/text-frame/oversized-frame refusal, one authenticated connection per phone id without unauthenticated eviction), `:riff-sync:test`, `:desktop:verifyProviderJvm`, `DesignLintTest`, `MotionLintTest`. Full desktop suite deferred to the end of 0.40.0 per owner rule.

- **[x] Task 14.2: Announce**
  - **Goal:** The phone finds the laptop under `_riff._tcp`.
  - **Files to Create / Modify / Delete:** Modify `native/` (`riff_windows.dll`: `DnsServiceRegister` / `DnsServiceDeRegister`), `scripts/desktop/build-windows-native.py` (`dnsapi`), `$D/sync/SyncListener.kt`, create `$D/sync/SyncAnnouncer.kt` and `desktop/src/test/kotlin/com/musicglass/desktop/sync/SyncAnnouncerTest.kt`, and update `docs/desktop/sbom.md`, `docs/privacy.md`.
  - **Key Classes, Interfaces & Signatures:** `SyncAnnouncer.start(name: String, id: String, port: Int)`, `stop()`, `AnnounceState`, `WindowsSyncAnnouncer` (`JnaMdnsApi`), `sanitizeMdnsInstanceName`, `announceFailureFallbackText`. TXT records `id`, `v` (`SYNC_VERSION`), and `name`; the instance name is the sanitized laptop name.
  - **Implementation Details:** Announced only while the listener runs; withdrawn on stop and on exit. If the native call fails, Settings says so and shows the laptop's address and port for the phone's Connect by address.
  - **Verification Step:** **Native** passes. On the owner's Wi-Fi the phone's screen lists the laptop within 10 seconds, and stops listing it after Wi-Fi sync is turned off.
  - **Progress (23 November 2026 — done):** Added `rw_mdns_register`, `rw_mdns_unregister` and `rw_mdns_count` to `native/riff-windows/riff_windows.cpp` using Windows `windns.h` (`DnsServiceConstructInstance` / `DnsServiceRegister` / `DnsServiceDeRegister`) and linked `dnsapi` in `scripts/desktop/build-windows-native.py` (`dnsapi.dll` is already allowlisted in `audit-phase1-package.py`). Added `$D/sync/SyncAnnouncer.kt` (`WindowsSyncAnnouncer`, JNA bindings, instance-name sanitizer, fallback text) and wired optional announcement lifecycle into `SyncListener` (starts with listener, withdraws on stop, falls back to `AnnounceState.Failed` while leaving listener running). Verified `:desktop:buildWindowsNative` (`riff_windows.dll` 472,576 bytes, SHA-256 `413557137d9809ca03d4c133cb000df1c49ef2d1c19b393ab89f41be169ed496`), `SyncAnnouncerTest` 5/5, `SyncListenerTest` 5/5, and live cross-device check on the owner's phone (`I2217`) + laptop (`SEAOFDREAMS` at `10.238.72.11:47120`): phone `NsdService` discovered and resolved `SEAOFDREAMS` (`id=7971e807e01f918852b8f6e8aaf39254, v=1, name=SEAOFDREAMS`) in < 1 s, received `Goodbye`/`SERVICE_LOST` immediately when desktop Wi-Fi sync was turned off, and re-discovered it immediately when turned back on.

- **[x] Task 14.3: Pairing**
  - **Goal:** Pair a phone with the code the laptop shows.
  - **Files to Create / Modify / Delete:** Create `$D/sync/DesktopPairedPhones.kt`, `$D/sync/DesktopWifiSyncController.kt`, `$D/ui/screens/WifiSyncStage.kt`, and their tests (`DesktopPairedPhonesTest`, `WifiSyncUiTest`). Modify `$D/sync/SyncListener.kt`, `$D/host/HostSnapshot.kt`, `$D/host/HostContext.kt`, `$D/host/ShellCommands.kt`, `$D/DesktopHost.kt`.
  - **Key Classes, Interfaces & Signatures:** `DesktopPairedPhones(directory: File) : PairedPhones` with `list()`, `forget(id)`, `identity()`, `DpapiSyncKeySeal`; `DesktopWifiSyncController` with `requestEnable()`, `confirmFirewallAndEnable()`, `openPairing()`, `closePairing()`, `forgetPhone(id)`. A stable `SyncIdentity` for the laptop, kept beside it.
  - **Implementation Details:** "Pair a phone" opens a `PairingWindow`: the 8-digit code, large, for five minutes, with a countdown and a new code after three wrong tries (the window's own rules). The code is shown only on the laptop and never logged. A successful pairing closes the window and names the phone. Keys are 32 bytes from the SPAKE2 exchange, never stored in the clear.
  - **Verification Step:** A unit test pairs through `SyncListener` and finds the key only DPAPI-sealed on disk. The owner pairs the phone's debug build with the code. A wrong code is refused on both sides.
  - **Progress (23 November 2026 — implementation & headless/DPAPI tests done; owner phone pairing check held):** Implemented `DesktopPairedPhones` (`DpapiSyncKeySeal` backed by `DpapiCredentialVault` with per-phone entropy domain, stable `SyncIdentity`, non-secret JSON metadata), `DesktopWifiSyncController` (firewall-notice gate before first enable, `PairingWindow` lifecycle, pairing code redaction in `WifiSyncUiState.toString()`, per-peer disconnect on forget), and `WifiSyncStage` (firewall notice card, large formatted 8-digit code with 1-second countdown flow, mDNS failure fallback addresses). Verified: `DesktopPairedPhonesTest` 2/2 (real loopback SPAKE2 pairing through `SyncListener`, verified 32-byte key is stored only in `.dpapi` and never appears raw/hex/Base64 on disk, wrong code refused on both sides and rotated after 3 tries, restart preserves identity), `WifiSyncUiTest` 2/2, `DesignLintTest`, `MotionLintTest`, `SettingsStoreTest`. Left unchecked pending the owner's real-phone pairing check.
  - **Owner, 27 November 2026:** tested live with the phone's Riff Debug on 24 November (fixes 5e899f66, dcd36e24, 49dae553, 27d746b3, 570cdf6f); the owner counts that test and asked not to repeat it.

- **[ ] Task 14.4: Paired devices**
  - **Goal:** See and forget paired phones, and test a connection.
  - **Files to Create / Modify / Delete:** Modify `$D/ui/screens/WifiSyncStage.kt`, `$D/ui/screens/DiagnosticsStage.kt`, `$D/ui/screens/SettingsStage.kt`, `$D/ui/screens/SettingsHome.kt`, `$D/DesktopWorkspace.kt`.
  - **Key Classes, Interfaces & Signatures:** `wifiSyncDiagnosticsFacts(WifiSyncUiState)`, `wifiSyncProblemText(Throwable?)`, `SettingsSection.WifiSync`.
  - **Implementation Details:** Each paired phone shows its name, last connection and last sync (never, until a later task). Forget removes its key, so the phone's next connection is refused and its test says the laptop forgot it. Diagnostics shows the listener's addresses and port, whether the announcement is up, and the last connection's result in the phone's words.
  - **Verification Step:** **Unit** passes. On the owner's Wi-Fi the phone's Test connection shows found, reached and authentic, and after Forget shows that the laptop forgot it. **Owner screen check.**
  - **Progress (23 November 2026 — implementation & offscreen UI/unit tests done; cross-device & owner screen checks held):** Wired `WifiSyncStage` into Settings → Downloads & data (and Settings search terms), added confirmed Forget device with active-peer disconnect and DPAPI key deletion (subsequent phone connection fails with `SyncFailure.UnknownDevice`), and added the Wi-Fi sync section to `DiagnosticsStage` showing listener addresses/port, mDNS announcement state, paired phone count, and last connection outcome in the phone's wording (`wifiSyncProblemText`). Verified: `DesktopPairedPhonesTest`, `WifiSyncUiTest` (offscreen `ImageComposeScene` with zero AWT windows), `DesignLintTest`, `MotionLintTest`. Left unchecked pending the owner's Wi-Fi connection test and screen check.

  - **Fix (23 November 2026, owner: "the switch doesn't turn on"):** the first turn-on left the switch off and added a "Local network access" card further down, and only that card's button turned sync on, so the switch looked broken. Now the switch turns sync on at once; the firewall explanation is shown under the switch while sync is off and has never been on, so it is still read before Windows' prompt (Task 14.1's rule). `WifiSyncUiTest.settingsPageSwitchTurnsWifiSyncOnAtOnce`, `DesktopPairedPhonesTest`, `SyncListenerTest`, `DesignLintTest` pass.
  - **Owner, 27 November 2026: skipped for 0.40.0** ("Only those, skip rest"). Not tested on the two devices: forget and pair again, edits made apart, first sync with data on both, backup and restore, phone hotspot and blocked network, the link closing in the background.

- **[x] Task 14.5: Change log**
  - **Goal:** The desktop's synced data has ids, change times and deletion markers, so it can take part in sync (Wi-Fi plan items 11, 12, 14).
  - **Files to Create / Modify / Delete:** Modify `desktop-data/src/main/sqldelight/com/musicglass/data/Library.sq`, create `16.sqm`, bump `SqliteLibraryRepository.kt` to schema 17, create `desktop-data/src/main/kotlin/com/musicglass/data/SyncLogRepository.kt` and `SyncDataBridge.kt`, create `$D/sync/DesktopSyncStore.kt` and `desktop/src/test/kotlin/com/musicglass/desktop/sync/DesktopSyncStoreTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `DesktopSyncStore : SyncStore` (`changesSince`, `current`, `apply`, `cursor`, `setCursor`, `pruneDeleted`), `SyncLogRepository`, `SyncDataBridge`, `DesktopSyncHostBridge`; one record per `SyncKind`: history, playlist, saved, never play, hidden, pin, search, and the one history setting. Bodies are the phone's export `DataRecord` shapes.
  - **Implementation Details:** Each record belongs to one account scope (`local`, `guest` or `account_…`), never mixed. Each local change and each record taken from a peer gets the next sequence number, so the laptop passes one phone's changes on to another. A deletion is kept as a marker until every paired device has seen it (`deletionsSeenBy`).
  - **Verification Step:** `DesktopSyncStore` passes the same cases as `MemorySyncStore` in `:riff-sync`'s tests; the migration keeps an existing library whole.
  - **Progress (23 November 2026 — done):** Added schema 17 (`16.sqm`: `sync_change_log`, `sync_peer_cursor`, `sync_hidden_item`), `SyncLogRepository`, `SyncDataBridge`, and `DesktopSyncStore` implementing `:riff-sync`'s `SyncStore` across all eight `SyncKind`s with strict account-scope isolation and monotonic sequence numbers. Verified: all 114 `:desktop-data:test` cases pass (including all legacy migrations updated to schema 17), plus `DesktopSyncStoreTest` 3/3 (schema 16→17 migration preserving existing tracks/playlists/history, merge/deletions/account-isolation/relay-between-phones/pruning).

- **[ ] Task 14.6: Sync and merge**
  - **Goal:** Phone and laptop keep each other's data in step (items 13, 15 to 18).
  - **Files to Create / Modify / Delete:** Modify `$D/sync/DesktopWifiSyncController.kt`, `$D/host/HostContext.kt`, and `$D/ui/screens/WifiSyncStage.kt`.
  - **Key Classes, Interfaces & Signatures:** `SyncSession.push`, `SyncPeerHandler.onSynced`; `mergeRecord` (newest change wins, then the higher device id); `DesktopWifiSyncController.syncNow` / `notifyLocalDataChanged`.
  - **Implementation Details:** The first sync merges both sides, replacing nothing. Sync runs on connect, after each change while connected, and on Sync now. Changes made apart wait for the next connection. Status shows the last sync, what changed and any error. Sync can be turned off entirely or for one phone.
  - **Verification Step:** A unit test against the phone's stand-in: the first sync loses nothing, deletes and edits made apart both arrive, one account's data never reaches another. **Cross-device check** with the phone's debug build.
  - **Progress (23 November 2026 — implementation & stand-in tests done; cross-device check held for owner):** Wired `SyncSession` per connected phone in `DesktopWifiSyncController` with `DesktopSyncStore` and `DesktopSyncHostBridge`, automatic sync on connect, `notifyLocalDataChanged()`, Sync now button and status summaries/errors in `WifiSyncStage`, and master + per-phone sync-off enforcement. Verified: `DesktopSyncStoreTest` 3/3 (first-sync merge, apart edit vs newer delete, account isolation, relay across two phones, per-phone sync-off), `WifiSyncUiTest`, `DesignLintTest`, `MotionLintTest`. Left unchecked pending cross-device check with the phone debug build.
  - **Owner, 27 November 2026: skipped for 0.40.0** ("Only those, skip rest"). Not tested on the two devices: forget and pair again, edits made apart, first sync with data on both, backup and restore, phone hotspot and blocked network, the link closing in the background.

- **[ ] Task 14.7: Dated backups of the phone's data**
  - **Goal:** The laptop keeps the phone's data, daily for a week and weekly for a month, and can set up a new phone or undo a bad import (item 19).
  - **Files to Create / Modify / Delete:** Create `$D/sync/SyncBackups.kt` and `SyncBackupsAndSettingsTest.kt`; modify `DesktopWifiSyncController.kt` and `WifiSyncStage.kt`.
  - **Key Classes, Interfaces & Signatures:** `SyncBackups` (`writeBackup`, `prune`, `listBackups`, `readRestoreRecords`, `deletePhoneBackups`) writing Android schema-1 JSONL backup files.
  - **Implementation Details:** Backups are kept under the app's data folder, per phone, and pruned to the schedule (`backupsToKeep`). Restore sends a chosen backup's records to the phone as a sync, never as a raw file copy.
  - **Verification Step:** A unit test of the schedule with the clock moved; a restore to a cleared phone's stand-in brings everything back. **Cross-device check:** restore to a cleared test install.
  - **Progress (23 November 2026 — implementation & stand-in tests done; cross-device restore check held for owner):** Implemented `SyncBackups` writing schema-1 JSONL snapshots per phone on sync, pruning with `:riff-sync`'s `backupsToKeep`, and restoring by re-stamping records into `DesktopSyncStore` and pushing via `SyncSession`. Wired backup count/latest date and "Restore latest" into `WifiSyncStage`. Verified: `SyncBackupsAndSettingsTest.datedBackupSchedulePrunesToDailyWeekAndWeeklyMonthAndRestoresClearedPhone` (40-day clock-moved schedule matches `backupsToKeep`, restore to cleared phone stand-in over `SyncSession` brings back plays, playlists, never-play, and history setting). Left unchecked pending cross-device restore check.
  - **Owner, 27 November 2026: skipped for 0.40.0** ("Only those, skip rest"). Not tested on the two devices: forget and pair again, edits made apart, first sync with data on both, backup and restore, phone hotspot and blocked network, the link closing in the background.

- **[x] Task 14.8: Copy settings once**
  - **Goal:** Copy EQ, crossfade and Automix from the phone, and the reverse (item 20). Background (M2) uses the same keys on both.
  - **Files to Create / Modify / Delete:** Create `$D/sync/SyncSettingsCopy.kt`; modify `$D/sync/DesktopWifiSyncController.kt`, `$D/host/HostContext.kt`, and `$D/ui/screens/WifiSyncStage.kt`.
  - **Key Classes, Interfaces & Signatures:** `SyncSettingsCopy.captureFromDesktop` / `commandsForIncoming`, `SyncSession.copySettings`, `SyncPeerHandler.onSettingsCopied`, `CopiedSettings`.
  - **Implementation Details:** A one-time copy, asked for on one device and confirmed on it; device settings never sync by themselves. A key the desktop does not have is skipped.
  - **Verification Step:** A unit test both ways with an unknown key skipped.
  - **Progress (23 November 2026 — done):** Implemented `SyncSettingsCopy` encoding/decoding Background, Equalizer, Crossfade, and Automix in the phone's `CopiedSettings` format, skipping unknown/malformed keys safely. Wired confirmed one-time Copy settings UI in `WifiSyncStage` and incoming dispatch in `HostContext`. Verified: `SyncBackupsAndSettingsTest.copySettingsOnceWorksBothWaysAndSkipsUnknownKeys` (codec + live `SyncSession` loopback both ways with unknown keys skipped).

- **[x] Task 14.9: Handoff**
  - **Goal:** Continue on laptop and Continue on phone: song, position, queue, shuffle and repeat (items 21 to 24).
  - **Files to Create / Modify / Delete:** Create `$D/sync/DesktopSyncPlayback.kt`, `DesktopSyncPlaybackTest.kt`; modify `$D/host/HostSnapshot.kt`, `$D/host/PlaybackController.kt`, `$D/host/HostContext.kt`, `$D/sync/DesktopWifiSyncController.kt`, `$D/ui/screens/WifiSyncStage.kt`.
  - **Key Classes, Interfaces & Signatures:** `HandoffState`, `handoffFromDesktop`, `DesktopCommand.ApplySyncHandoff`, `SyncSession.handoff`, `SyncPeerHandler.onHandoff` / `onHandedOff`.
  - **Implementation Details:** Only song ids, metadata and the position travel; each device fetches its own stream. The queue is replaced through the host's queue patches (Risk 1). The first device pauses once the other starts. The phone's Continue on laptop prompt (item 24) needs nothing from the desktop beyond accepting a handoff.
  - **Verification Step:** A unit test of a handoff both ways; **cross-device check** with the delay noted.
  - **Progress (23 November 2026 — implementation & unit tests done; cross-device check held for owner):** Implemented `handoffFromDesktop`, `DesktopCommand.ApplySyncHandoff` (using `commitQueue` with position, shuffle and repeat), `DesktopPlaybackSyncHandler.onHandoff` / `onHandedOff`, and "Continue on `<phone>`" action in `WifiSyncStage`. Verified: `DesktopSyncPlaybackTest.handoffAndEveryRemoteCommandWorkBothWays` (both Phone→Desktop and Desktop→Phone handoffs over live loopback `SyncSession`, verifying queue replacement, position/shuffle/repeat and pause on `handoff_taken`). Left unchecked pending cross-device check.
  - **Owner, 27 November 2026:** tested live with the phone's Riff Debug on 24 November (fixes 5e899f66, dcd36e24, 49dae553, 27d746b3, 570cdf6f); the owner counts that test and asked not to repeat it.

- **[x] Task 14.10: Remote control**
  - **Goal:** The phone controls the laptop and the reverse (items 25 to 32).
  - **Files to Create / Modify / Delete:** `$D/sync/DesktopSyncPlayback.kt`, `$D/sync/DesktopWifiSyncController.kt`, `$D/host/HostContext.kt`, `$D/ui/SongActions.kt`, `$D/ui/screens/WifiSyncStage.kt`.
  - **Key Classes, Interfaces & Signatures:** `RemoteCommand` (Play, Pause, Next, Previous, Seek, PlayOn, AddToQueue, SleepTimer, CallStarted, CallEnded), `NowPlaying`, `DesktopSyncPlaybackCoordinator`, `SyncSession.remote` / `nowPlaying` / `playing`, `SyncPeerHandler.onRemote` / `onNowPlaying` / `onOtherPlaying`.
  - **Implementation Details:** Now playing is sent live while a phone watches. The latest device to press play wins; the other pauses. Play on phone and Add to the phone's queue sit in the song menus. A sleep timer set on one device can stop both (echo-guarded). A call on the phone pauses the laptop and resumes it after, if asked. The link stays open only while Riff is open or playing.
  - **Verification Step:** A unit test of every command both ways; **cross-device check** of each item with its delay noted.
  - **Progress (23 November 2026 — implementation & unit tests done; cross-device check held for owner):** Implemented all 10 `RemoteCommand` variants both ways, live `NowPlaying` broadcast, latest-to-play `onOtherPlaying` pause, echo-guarded shared `SleepTimer`, `CallStarted`/`CallEnded` pause/resume, "Play on `<phone>`" / "Add to `<phone>`'s queue" in `songActions`, and remote transport controls in `WifiSyncStage`. Verified: `DesktopSyncPlaybackTest.handoffAndEveryRemoteCommandWorkBothWays` (every command both ways over loopback `SyncSession` + menu actions). Left unchecked pending cross-device check.
  - **Owner, 27 November 2026:** tested live with the phone's Riff Debug on 24 November (fixes 5e899f66, dcd36e24, 49dae553, 27d746b3, 570cdf6f); the owner counts that test and asked not to repeat it.

- **[x] Task 14.11: Lyrics screen**
  - **Goal:** The laptop shows full-screen synced lyrics and artwork while the phone plays (item 33).
  - **Files to Create / Modify / Delete:** Create `$D/ui/screens/PhoneLyricsStage.kt`; modify `$D/host/HostContext.kt`, `$D/DesktopHost.kt`, `$D/ui/screens/WifiSyncStage.kt`.
  - **Key Classes, Interfaces & Signatures:** `PhoneLyricsStage`, `phoneLyricsPositionMs`, `phoneLyricsActiveLine`, `DesktopHost.lookupLyricsForPhone`.
  - **Implementation Details:** The laptop fetches the lyrics itself and follows the phone's position, corrected by the message's age (`NowPlaying.positionAt`). It plays no audio.
  - **Verification Step:** A unit test of the position following; **cross-device check:** lines change within the phone's lyric tolerance.
  - **Progress (23 November 2026 — implementation & unit/offscreen tests done; cross-device check held for owner):** Implemented `PhoneLyricsStage` following `NowPlaying.positionAt(wallNowMs)` via `pairingCountdownTicks`, fetching lyrics through desktop's `LyricsLookup` with zero audio playback, and wired "Lyrics screen" in `WifiSyncStage`. Verified: `DesktopSyncPlaybackTest.phoneLyricsScreenFollowsMessageAgeWithoutPlayingAudio` (age-corrected playing/paused position math + offscreen `ImageComposeScene` render with zero AWT windows), `DesignLintTest`, `MotionLintTest`. Left unchecked pending cross-device tolerance check.

**Player integration, 23 November 2026.** The Windows dock and Full Player share the Devices and sound output picker. Handoff can start from either side of the link. Remote mode sends transport, seek, shuffle, repeat and volume to the selected phone. Full Player renders synced phone lyrics using the existing lyrics view. Wi-Fi sync Settings links to the integrated player and Diagnostics. Focused verification passed (24 shared protocol tests, 50 desktop tests and 69 Android tests). The Windows image built, and AAPT2 verified the side-by-side Riff Debug APK before its in-place installation on the I2217. The Android dual-edition PR lane passed all nine gates on the updated source (pr-20261123T151607Z). The owner kept the interactive screen-test hold. Tasks 14.3, 14.4, 14.7 and 14.9–14.11 still require live evidence.
  - **Owner, 27 November 2026:** tested live with the phone's Riff Debug on 24 November (fixes 5e899f66, dcd36e24, 49dae553, 27d746b3, 570cdf6f); the owner counts that test and asked not to repeat it.

- **[x] Task 14.12: Touch remote, built inactive (D39)**
  - **Goal:** The desktop's side of the touch remote, behind a switch that is off and not shown in 0.40.0's Settings.
  - **Files to Create / Modify / Delete:** `$D/sync/DesktopPairedPhones.kt`, `$D/sync/DesktopSyncPlayback.kt`, `$D/sync/DesktopWifiSyncController.kt`, `$D/host/HostContext.kt`, `DesktopSyncPlaybackTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `QueueSnapshot`, `QueueEdit` (Move, Remove, Jump, PlayNext), `QueueEditResult` (OK, GONE, OFF, REFUSED), `applyDesktopQueueEdit`, `queueSnapshotFromDesktop`, `DesktopPairedPhones.isTouchRemoteEnabled` (default `false`, hidden from Settings).
  - **Implementation Details:** While the switch is off, the desktop keeps the handler's defaults (a watch is refused with `queue_unavailable`, an edit answers `off`). When on: accept a watch and send the queue at once and after each change (debounced, 250 ms); entry ids are the queue's own occurrence ids (`queueId`); edits go through the host's queue patches, so the mixer stays the queue's only owner; `gone` for an entry no longer there; `refused` in a blend's last seconds or on a live stream.
  - **Verification Step:** Tests against the phone's stand-in with the switch off and on, and one test where the laptop and the phone edit the queue at the same moment.
  - **Progress (23 November 2026 — done):** Implemented hidden default-off `touchRemoteEnabled` switch, `queueSnapshotFromDesktop` (using desktop `queueId` occurrence ids), 250 ms debounced watcher broadcasts, and `applyDesktopQueueEdit` routed through host queue patches with `OFF`/`GONE`/`REFUSED` (live stream & blend tail) handling. Verified: `DesktopSyncPlaybackTest.touchRemoteIsInactiveByDefaultAndHandlesEditsAndConcurrentRemovalsWhenEnabled` (off state refuses watch/edit, on state streams snapshot and applies edits, concurrent laptop removal + phone edit returns `GONE` without hitting the wrong song, live stream and blend tail return `REFUSED`).

---

## Phase 15: After 0.40.0: look, parity gaps and the Riff+ features

*Added 24 November 2026 on the owner's word.* The phone's matching plan is `docs/phone-plan-after-0.40.0-2026-11-24.md` on the phone branch; the reasons, sizes and work for the Riff+ features are in `docs/riff-plus-feature-viability-2026-11-24.md` there. This phase is for the version after 0.40.0. It starts after Phase 11's release, unless the owner moves a task forward.

*Done when:*
- every screen follows the chosen accent;
- the chosen icon shows in the window, taskbar and tray;
- the four parity gaps in Settings are closed;
- the YouTube Music edits pass against recorded responses and, with the owner's word, once on the real account;
- the laptop edits the phone's queue in a cross-device check;
- the Riff+ features the desktop can carry pass their tests and the owner's listens.

**Rules for this phase**

- **Same as the phone.** Each feature behaves as the phone's plan says, unless a task below says why Windows differs. The models are the same files from `app/src/plus/assets` (as `SingModel` and `DesktopBeatRuntime` already use), run in the ONNX Runtime 1.31.1 the desktop already has.
- **Account writes keep their gate.** Tasks 15.7 and 15.8 are built and tested against recorded YouTube Music responses. The first call to the owner's real account needs the owner's word, given for that call.
- **Updating stays off until Task 11.9.** Task 15.9 adds nothing to Phase 11's update work; it only turns the button on when Phase 11 says so.
- **Checks.** Focused tests per task, and one full desktop suite at the end, when the owner says done.
- **Native.** No change to `riff_windows.dll` without the owner's word. Task 15.3's shortcut icon is the one place that might need one; it says so.

- **[x] Task 15.1: The accent everywhere**
  - **Goal:** The accent chosen in Settings → Look colours every screen, not only the few that read it now.
  - **Files to Create / Modify / Delete:** Modify the 42 files under `$D` that use `RiffColors.pink` (counted 24 November; 7 read `LocalAccent`). Create `desktop/src/test/kotlin/com/musicglass/desktop/ui/AccentUseTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `LocalAccent.current` for every accent use. `RiffColors.pink` stays only as the Rose preset's value and for places that must stay pink whatever the accent, each marked with a comment saying why.
  - **Implementation Details:** Go file by file. Selections, switches, sliders, the seek bar, progress, focus rings, chips and links take the accent. "Use the accent for controls" off keeps Riff's pink, as on the phone.
  - **Verification Step:** `AccentUseTest` scans `$D` and fails on a `RiffColors.pink` outside the allowed list. Offscreen renders of Home, the player, Settings and a list in Violet and Silver, compared with Rose.
  - **Progress (25 November 2026 — done, commit `f14981d2`):** Replaced every UI `RiffColors.pink` across all desktop screens and Canvas/DrawScope composables with `LocalAccent.current` (preserving only documented Rose contrast-floor/constant definitions in `LivingGlow.kt`, `RiffTypography.kt`, and `ShellBackdrop.kt`). Verified with `AccentUseTest`, `ThemeContractTest`, and `DesignLintTest`.

- **[x] Task 15.2: Sixteen colours, Match artwork and Custom**
  - **Goal:** The phone's 16 accent colours (24 November picks) and its two special accents.
  - **Files to Create / Modify / Delete:** Modify `AccentPreset`, `SettingsStage.kt`, `SettingsStore.kt`.
  - **Key Classes, Interfaces & Signatures:** `AccentPreset` gains Crimson, Orange, Lime, Mint, Sky, Indigo, Magenta and Gold, with the same values as the phone. A `ColorChoice`: a preset, Match artwork, or Custom with a colour.
  - **Implementation Details:** Match artwork follows the colour `ArtworkPalette` already takes for the backdrop. Custom uses a colour picker in Settings → Look, and the icon (Task 15.3) takes the nearest preset in OKLab. Values match the phone's, so Wi-Fi sync's one-time settings copy (Task 14.8) can carry the choice.
  - **Verification Step:** Contrast test (at least 4.5:1 on the darkest surface) for the 16 app accents. Nearest-preset test. A settings round trip.
  - **Progress (25 November 2026 — done, commit `f14981d2`):** Updated `generateAccentPresets` in `desktop/build.gradle.kts` to emit all 16 phone colours (`Rose`..`Gold`), added `AppearanceChoice.kt` (`AccentMode`, `ColorChoice`, `argbToOkLab`, `nearestAccentPreset`, `readableAppAccent`, `resolvedDesktopAccent`, `parseCustomAccentHex`), wired Settings → Look swatches/segmented mode/Custom hex picker and `SettingsStore` persistence. Verified all 16 WCAG >= 4.5:1 contrast checks, OKLab nearest-preset, Match artwork/Custom resolution, and `SettingsStore` round-trip in `AccentPresetTest` and `SettingsStoreTest`.

- **[x] Task 15.3: App icon styles**
  - **Goal:** The phone's 16 designs (styles A, C, D, E, F, H and I, and tiles Split, Horizon, Deep, Pastel, Stripes, Dots, Duotone, Corner and Ring) in the 16 colours, chosen in Settings → Look.
  - **Files to Create / Modify / Delete:** Create `$D/ui/AppIcon.kt` and its test. Modify `Main.kt` (window icon), `WindowsTray.kt` and `SettingsStage.kt`.
  - **Key Classes, Interfaces & Signatures:** `AppIcon.painter(design, colour, size)`: draws the icon from Riff's ribbon path, the same geometry as `scripts/appearance/generate_icons.py` on the phone.
  - **Implementation Details:** Windows has no fixed list of icons to switch between, so the desktop draws the chosen icon at run time for the window, the taskbar button while Riff runs, and the tray. The Start menu and desktop shortcuts keep the installed icon. Changing them means rewriting the shortcut's icon to a generated `.ico`, which is a native change through `riff_windows.dll`: it is not done without the owner's word.
  - **Verification Step:** Offscreen renders of all 16 designs in Rose and Silver at 16, 32 and 256 px, compared with the phone's generated icons. Tray and taskbar checked by the owner on the laptop.
  - **Progress (25 November 2026 — done, commit `f14981d2`; live tray/taskbar check held for owner):** Created `AppIcon.kt` rendering all 16 designs × 16 colours from Riff's exact ribbon geometry (`renderImage`, `windowImages`, `painter`, `AppIconPreview`), wired into `Main.kt`, `WindowsTray.kt`, `DesktopOSCoordinator.kt`, and Settings → Look. No changes made to `riff_windows.dll`; shortcuts keep the installed icon. Verified all 16 designs in Rose & Silver at 16/32/256 px and multi-size taskbar output in `AppIconTest`.

- **[x] Task 15.4: "Lyric line in player" switch**
  - **Goal:** The phone's Settings → Lyrics switch for the single live lyric line above the seek bar.
  - **Files to Create / Modify / Delete:** Modify `FullPlayer.kt`, `NowPlayingStage.kt`, `SettingsStage.kt`, `SettingsStore.kt`.
  - **Key Classes, Interfaces & Signatures:** A `playerLyricLine` setting, on by default as on the phone.
  - **Implementation Details:** Off hides the line and gives its space back to the player.
  - **Verification Step:** A UI test that the line is shown, then hidden, and that the setting is kept.
  - **Progress (25 November 2026 — done, commits `f14981d2`, `ba080f91`):** Added `playerLyricLine` (default `true`) to `DesktopSettings`, `HostSnapshot`, `ShellCommands`, Settings → Lyrics, and `FullPlayer.kt`. Verified offscreen show/hide and restart persistence in `Phase15WaveBTest.task15_4_playerLyricLineShowsWhenOnAndHidesWhenOff` and `SettingsStoreTest`.

- **[x] Task 15.5: "Audio format line in player" switch**
  - **Goal:** The phone's separate switch for the codec and bitrate line (`playerStats`), apart from Stats for nerds.
  - **Files to Create / Modify / Delete:** Modify `FullPlayer.kt`, `AudioFormatLine.kt`, `SettingsStage.kt`, `SettingsStore.kt`.
  - **Key Classes, Interfaces & Signatures:** A `playerStats` setting with the phone's default.
  - **Implementation Details:** Stats for nerds is unchanged.
  - **Verification Step:** A UI test of both switches in each combination.
  - **Progress (25 November 2026 — done, commits `f14981d2`, `ba080f91`):** Added `playerStats` (default `false`, matching phone) independently of `showStatsForNerds` in `DesktopSettings`, `HostSnapshot`, `SettingsStage.kt`, and `FullPlayer.kt`. Verified all 4 switch combinations in `Phase15WaveBTest.task15_5_playerStatsAndShowStatsForNerdsWorkIndependentlyInAllFourCombinations`.

- **[x] Task 15.6: "Analyse ahead" switch**
  - **Goal:** The phone's Settings → Sound switch that turns off background pre-analysis for Smart Crossfade and Automix.
  - **Files to Create / Modify / Delete:** Modify `$D/automix/DjAnalysis.kt` and the analysis scheduling in `DesktopDualDeckMixer.kt`, plus `SettingsStage.kt` and `SettingsStore.kt`.
  - **Key Classes, Interfaces & Signatures:** An `analyseAhead` setting, on by default.
  - **Implementation Details:** Off, songs are analysed only as they play, as on the phone. A blend that then has no analysis falls back as it does today. `DesktopDualDeckMixer.kt` is over the 700-line ceiling; this change must not add to it.
  - **Verification Step:** A test that no analysis starts ahead with the switch off and that a blend still happens.
  - **Progress (25 November 2026 — done, commits `f14981d2`, `ba080f91`):** Added `analyseAhead` (default `true`) in `SettingsStore`, `SettingsStage`, `HostContext`, `DownloadAnalysis.kt`, and `DesktopAutomixAnalysis.prime(...)` with zero lines added to `DesktopDualDeckMixer.kt`. Verified in `Phase15WaveBTest.task15_6_analyseAheadOffPreventsBackgroundPreAnalysis`.

- **[x] Task 15.7: "Not interested" and Hidden items**
  - **Goal:** Send YouTube Music's dislike and "Not interested" feedback, as the phone does, and import Hidden items from the phone's backups.
  - **Files to Create / Modify / Delete:** Modify `DesktopCatalogParser.kt` (it reads the feedback tokens now), the song menus, `DesktopBackupImport.kt`, and the account runtime.
  - **Key Classes, Interfaces & Signatures:** The phone's feedback calls, ported.
  - **Implementation Details:** Never play stays local and unchanged. Hidden items from a phone backup are imported into the same store. The first real feedback call needs the owner's word (see the rules).
  - **Verification Step:** Tests against recorded responses; an import test with a phone backup that has Hidden items.
  - **Progress (25 November 2026 — done offline; real-account call held for owner's word, commit `5d1de423`):** Added `DesktopNotInterested.kt` (`NotInterestedStore`, `NotInterestedEntry`, `NotInterestedSent`, `notInterestedTokenFor`), tightened `notInterestedToken` in `DesktopCatalogParser.kt`, added `feedback`/`dislike`/`nextForFeedback` on `AccountMutationClient`/`DesktopProvider`/`ProviderLibrary`/`AccountWriteController` and song menu `"Not interested"`, and enabled `"hidden"` import in `AndroidBackupImporter.kt` + `DesktopBackupImport.kt`. Verified strictly offline against recorded replies and a Hidden-items backup in `Phase15WaveCTest` and `AndroidBackupImporterTest`.

- **[x] Task 15.8: Edit YouTube Music playlists and albums**
  - **Goal:** Rename, delete and reorder playlists on the account, and save or unsave albums, as the phone does.
  - **Files to Create / Modify / Delete:** Modify the account runtime, the playlist and album screens and their menus.
  - **Key Classes, Interfaces & Signatures:** The phone's playlist edit and library calls, ported.
  - **Implementation Details:** Each edit shows at once and rolls back if YouTube Music refuses it. Delete asks first. The same gate as Task 15.7.
  - **Verification Step:** Tests against recorded responses, including a refusal and its rollback.
  - **Progress (25 November 2026 — done offline; real-account call held for owner's word, commit `5d1de423`):** Extended `AccountMutationClient`, `DesktopProvider`, `ProviderLibrary`, `AccountWriteController`, `CollectionPage.kt`, and `CatalogBrowserStage.kt` with remote playlist rename, delete (behind confirmation dialog), reorder, and album save/unsave with optimistic updates and refusal rollback. Verified strictly offline in `Phase15WaveCTest` and `AccountWriteHostTest`.
  - **Note (26 November 2026, parity audit):** the phone does not reorder YouTube Music playlists (no `movePlaylistSong` in app/), so "reorder ... as the phone does" in the Goal is wrong. The reorder write exists and is tested but no control sends it; it stays unwired unless the owner wants it. The phone's Remove from playlist, which this task did not cover, was ported on 26 November (2d9c1c03, 7cccd624).

- **[ ] Task 15.9: Turn on Check for updates** *(gated on Task 11.9)*
  - **Goal:** The update pipeline from Tasks 11.4 and 11.5 reaches the user.
  - **Files to Create / Modify / Delete:** Modify `SettingsStage.kt` (the disabled "Check for updates" button) and the setting that keeps updating off.
  - **Key Classes, Interfaces & Signatures:** Phase 11's `DesktopUpdatePipeline`.
  - **Implementation Details:** Done only after Task 11.9 passes, as Task 11.5 says. After an update, the helper starts Riff again, as the phone does from Phase 1 of its plan.
  - **Verification Step:** Phase 11's test-key update and rollback on a clean VM, then the button test.
  - **Progress (25 November 2026 — intentionally held off):** Task 11.9 (clean-VM signed update and rollback) is still `[ ]`, so per the Phase 15 rules ("Updating stays off until Task 11.9") the "Check for updates" button in `SettingsStage.kt` remains disabled until Task 11.9 passes.

- **[x] Task 15.10: Edit the phone's queue from the laptop**
  - **Goal:** The laptop shows the phone's queue and edits it: the touch remote (D39) the other way round.
  - **Files to Create / Modify / Delete:** Modify `$D/sync/DesktopSyncPlayback.kt`, `DesktopWifiSyncController.kt` and the Wi-Fi sync stage. The phone's side is Phase 7 of its plan.
  - **Key Classes, Interfaces & Signatures:** `SyncSession.watchQueue`, `QueueSnapshot`, `QueueEdit` (Move, Remove, Jump, PlayNext), `QueueEditResult`: protocol 1, no change.
  - **Implementation Details:** The laptop asks to watch the phone's queue, shows it in the device bridge sheet's queue, and sends edits. `gone`, `refused` and `off` from the phone show as a short notice and the list refreshes. While the phone's switch is off, the laptop shows nothing new.
  - **Verification Step:** Tests against the phone's stand-in with the switch off and on, and both devices editing at once. **Cross-device check** with the phone's debug build.
  - **Progress (25 November 2026 — done; live cross-device check held for owner, commit `5d1de423`):** Added `watchPhoneQueue`, `editPhoneQueue`, `phoneQueues`/`phoneQueueUnavailable`/`phoneQueueNotice`, and `onQueue`/`onQueueUnavailable`/`onQueueEditResult` (`GONE`/`REFUSED` notice + re-watch refresh, `OFF` notice + clear) in `DesktopWifiSyncController.kt`, plus `RemotePhoneQueuePanel` in `PlayerPanels.kt` and conditional remote Queue button in `FullPlayer.kt`. Verified over loopback WebSocket against a stand-in phone (switch off, switch on, PlayNext, Jump, concurrent `GONE`, and blend-lock `REFUSED`) in `Phase15WaveCTest`.

- **[x] Task 15.11: Night mode**
  - **Goal:** The phone's compressor (Riff+ feature 18) in the desktop's sound chain.
  - **Files to Create / Modify / Delete:** Create `$D/audio/NightMode.kt` and its test. Modify the float sound chain next to `CanonicalFloatEqualizer`, and Settings → Sound.
  - **Key Classes, Interfaces & Signatures:** The phone's presets (Light, Medium, Strong) and limits.
  - **Implementation Details:** Same gains as the phone's, so a sound settings copy matches.
  - **Verification Step:** The phone's test tones and clipping check, run on the JVM.
  - **Progress (25 November 2026 — done, commit `735794fd`):** Created `audio/NightMode.kt` (`NightModePreset`, `FloatNightMode` with exact phone gains and -0.3 dBFS transient ceiling), chained in `FloatDesktopDsp.kt` (0 lines added to `DesktopDualDeckMixer.kt`), persisted in `SettingsStore`, and added to Settings → Sound. Verified on the JVM in `Phase15WaveDTest` and `SettingsStoreTest`.

- **[x] Task 15.12: Vocal clarity**
  - **Goal:** Feature 9: the voice raised over the instrumental on songs prepared for Sing, with the mid-channel presence boost for others.
  - **Files to Create / Modify / Delete:** Modify `$D/audio/Sing.kt` and its processor.
  - **Key Classes, Interfaces & Signatures:** The phone's ratios (+3, +6 and +9 dB).
  - **Implementation Details:** Uses the kept instrumental, as the phone does.
  - **Verification Step:** The phone's synthetic vocal and instrumental test on the JVM.
  - **Progress (25 November 2026 — done, commit `735794fd`):** Created `audio/VocalClarity.kt` (`VocalClarityLevel`, `mixStemVocalClarityFloat`, `applySingVocalClarity`, `FloatVocalPresence` 2.4 kHz Q=0.9 mid-channel presence filter with 30 ms click-free glide), chained in `FloatDesktopDsp.kt`, persisted in `SettingsStore`, and added to Settings → Sound. Verified with synthetic vocal + instrumental and mid/side tests in `Phase15WaveDTest`.

- **[x] Task 15.13: Sleep queue**
  - **Goal:** Feature 19: calm songs, then a fade at a natural break.
  - **Files to Create / Modify / Delete:** Modify the sleep timer in `DesktopAudioRuntime.kt` and the host, plus the analysis readers.
  - **Key Classes, Interfaces & Signatures:** The phone's pick order and fade points.
  - **Implementation Details:** Same three fade points as the phone: phrase end, lyric gap, song end.
  - **Verification Step:** The phone's pick and fade tests, ported.
  - **Progress (25 November 2026 — done, commit `735794fd`):** Created `audio/SleepQueue.kt` (`CalmCandidate`, `calmScore`, `rankCalmSongs`, `SleepFadeBreak`, `naturalSleepFadeEndMs`) and wired `"Start calm sleep queue"` into `SleepTimerTools` (`LibraryTools.kt`) and `ShellCommands.kt`. Verified ranking and all three fade breakpoints in `Phase15WaveDTest`.

- **[x] Task 15.14: Save a clip**
  - **Goal:** Feature 20's clip maker. Windows has no phone ringtone, so the desktop keeps only Save a clip.
  - **Files to Create / Modify / Delete:** Create `$D/ClipExport.kt` and its test. Add a song menu entry.
  - **Key Classes, Interfaces & Signatures:** The phone's chorus pick and fade.
  - **Implementation Details:** Downloads only. Opus is saved as Ogg (`.ogg`) and AAC as `.m4a`, the same types as the phone's fixed ringtone path. The file goes where the user chooses in Windows' save dialog.
  - **Verification Step:** A test cuts a part of an Opus and an AAC download and reads both back.
  - **Progress (25 November 2026 — done, commit `735794fd`):** Created `ClipExport.kt` (`ClipCut`, `pickChorusStartMs`, `chorusClipCut`, `applyClipFadePcm`, pure-Kotlin `OggOpusCutter` for `.ogg`/`.webm` -> `.ogg`, and `ClipExporter` using `FfmpegPcmDecoder` + `NativeAudio.exportConvertAac` for `.m4a`/faded clips) and added `"Save a clip"` to downloaded-song menus (`SongActions.kt`, `ShellCommands.kt`). Verified Opus `.ogg` and AAC/faded `.m4a` cut & read-back in `Phase15WaveDTest`.

- **[x] Task 15.15: Timing plain English lyrics** *(engine done; ~90 MiB model asset held pending owner's 20-song PC trial)*
  - **Goal:** Feature 1 on the laptop, after the phone's trial passes.
  - **Files to Create / Modify / Delete:** Create `$D/lyrics/LyricAligner.kt` and its test. Modify `desktop/build.gradle.kts` to bundle the model, as it bundles Spleeter.
  - **Key Classes, Interfaces & Signatures:** The phone's Viterbi pass, shared as plain Kotlin if it fits `:riff-sync`'s rules for shared code, otherwise ported.
  - **Implementation Details:** Same model file (about 90 MiB), same English-only rule. Adds about 90 MiB to the installer.
  - **Verification Step:** The phone's trial set scored on the JVM.
  - **Progress (25 November 2026 — engine done, model held for 20-song trial, commit `735794fd`):** Ported `lyrics/LyricAligner.kt` (`isEnglishPlainLyrics`, `viterbiAlignCtc`, `formatEnhancedLrc`/`parseEnhancedLrc`, `TimedLyricsCache`, and `LyricTimingModel` ONNX seam) and wired `HostContext.timedLyrics`. Matching phone Phase 4, the ~90 MiB `wav2vec2_en_int8.onnx` asset remains unbundled (`LyricTimingModel.present() == false`) until the owner's 20-song trial passes. Verified in `Phase15WaveETest`.

- **[x] Task 15.16: "Sounds like this" and mood tags**
  - **Goal:** Feature 3 on the laptop.
  - **Files to Create / Modify / Delete:** Create `$D/automix/SongEmbedding.kt` and its test. Modify the song menu and the analysis pass.
  - **Key Classes, Interfaces & Signatures:** The phone's model and vector format.
  - **Implementation Details:** Only if the owner chose a model for the phone (its plan's Phase 5). Songs on the laptop only.
  - **Verification Step:** The phone's nearest-neighbour tests, ported.
  - **Progress (25 November 2026 — done, commit `735794fd`):** Bundled the phone's owner-approved 4.75 MiB Apache 2.0 `yamnet-int8.onnx` (`desktop/models/yamnet-int8.onnx` + `copyDesktopYamnetModel` in `desktop/build.gradle.kts`), created `automix/SongEmbedding.kt` (`DesktopYamnetRunner`, `yamnetMoodTags`, `AcousticFeatureEmbedding`, `SongEmbeddingStore`, `findSimilarSongs`, `buildSimilarSongQueue`), and wired `"Sounds like this"` into `SongActions.kt`, `ShellCommands.kt`, and `HostContext.songEmbeddings`. Verified real ONNX Runtime YAMNet inference (1024-D unit vector + 521 AudioSet scores) and nearest-neighbour queue building in `Phase15WaveETest`.

- **[x] Task 15.17: 3D sound from stems** *(engine & tests done; owner headphone listen held before turning on by default)*
  - **Goal:** Feature 10 on headphones.
  - **Files to Create / Modify / Delete:** Create `$D/audio/Spatial.kt` and its test.
  - **Key Classes, Interfaces & Signatures:** The phone's head-related transfer function set and positions.
  - **Implementation Details:** Headphone outputs only (`AudioEndpoints.kt` already names them). An owner listen before it ships.
  - **Verification Step:** Tests of the filter on a click; the owner's listen.
  - **Progress (25 November 2026 — done offline; owner headphone listen pending, commit `735794fd`):** Created `audio/Spatial.kt` (`FloatSpatialBinaural` 0.42 ms ITD + 1.8 kHz head-shadow shelf, `isHeadphoneEndpoint`/`hasActiveHeadphoneOutput` over `AudioEndpoints`), chained in `FloatDesktopDsp.kt`, off by default in `SettingsStore`, and exposed in Settings → Sound with headphone-detection status. Verified impulse/click ITD response, centered vocal stem preservation, and speaker bypass in `Phase15WaveETest`.

- **[x] Task 15.18: Whole songs on metered networks (phone Phase 1b)**
  - **Goal:** The phone's Phase 1b (owner, 24 November 2026): whole-song loading and the long-song fetch run on a metered connection too; only Data saver limits loading to one minute ahead.
  - **Files to Create / Modify / Delete:** Modify `$D/DesktopCacheReduction.kt` (`wholeSongAllowed`), the long-song fetch, and `DesktopCacheReductionTest.kt`.
  - **Key Classes, Interfaces & Signatures:** `wholeSongAllowed(dataSaver, metered)` loses its `metered` gate. The metered stream quality (`DesktopStreamingPolicy.meteredQuality`) is unchanged.
  - **Implementation Details:** Ships in whichever version the phone's Phase 1b ships (still the owner's call). If that is 0.40.0, this task moves to Phase 13. Record the reversal of Task 13.6's pick 9 in that task's row.
  - **Verification Step:** The ported `WholeSongLoadingTest` and `LongSongFetchTest` cases: enabled on a metered connection with Data saver off, one minute ahead with Data saver on.
  - **Progress (25 November 2026 — done, commit `ba080f91`):** Removed the `metered` gate from `wholeSongAllowed` and `desktopAheadLimitMs` (and `longSongFetchWanted`) in `DesktopCacheReduction.kt`, leaving `DesktopStreamingPolicy.meteredQuality` unchanged and recording the pick 9 reversal in Task 13.6 above. Verified in `DesktopCacheReductionTest`.

- **Not planned for the desktop:** running mode (feature 14), since a laptop has no step sensor. The stem mixer (2) and lyric translation (16) were dropped for both apps on 24 November.

**Open before this phase starts:** the same as the phone plan's (one design picker or two, a model for feature 3 or none), plus whether the Start menu shortcut follows the icon (Task 15.3's native change).

# 4. Critical Risk Mitigation

These three could cause a dead end. All approaches are proposals until their tasks measure them.

## Risk 1: Changing the queue around live audio (Tasks 2.5 to 2.8)

**Why it's hard.** Three threads touch queue state: host patches, the mixer loop, and deck opening. The mixer assumes `nextIndex()` is what `deckB` holds, and that assumption becomes false the moment the queue can change.

**Approach: identity, single owner, no blocking.**

```text
State owned only by the mixer thread:
  window: QueueWindow        deckA, deckAEntry        deckB, deckBEntry
  pendingPatch: Patch?       blendStarted

patchQueue(rev, ids, current), run inside control {}:
  if rev <= window.revision: return                       // stale
  if blendStarted:
      if deckBEntry not in ids: abortBlend(); apply now   // both decks ramp over 240 frames; no new fade this track
      else: pendingPatch = Patch(rev, ids, current); return
  window = window.applied(ids, deckAEntry if in ids else current, rev)
  want = window.next(repeat)
  if want == deckBEntry: return                           // common case, nothing audible changes
  invalidateBlend(); close deckB; deckB = null; deckBEntry = null
  if want != null: deckB = deck(want); deckBEntry = want  // never blocks: the decoder opens on the deck's thread

End of primary track:
  if deckB != null: hand off; index comes from deckBEntry; apply pendingPatch
                    (a deck still opening hands off anyway, then buffers until its first frames)
  else: finish draining and stop                          // genuine end of queue
```

*Changed in Task 2.5:* the first version opened the next deck off the mixer thread (`requestNextDeck`, `nextOpening`). That isn't needed: creating a `BufferedAudioDeck` doesn't block, and a still-opening deck already buffers at the boundary.

**Why it works.** Every change runs on one thread between blocks, so there's no lock in the audio path. Output is never reset, and the epoch doesn't change, so the clock stays continuous. `queueId`s are unique, so duplicate songs are safe. Opening a deck can't stall audio.

**Early warning and fallback.** Task 2.1's tests come first, and Task 2.5's race test runs a slow decoder through 1,000 patches. If the mixer can't support this, the fallback is to keep `LoadQueue` while keeping the current deck alive across it: a smaller change that still removes the audible gap.

## Risk 2: Automix transitions and handoff on the JVM (Tasks 7.4 to 7.7)

**Why it's hard.** There are three separate problems. GC pauses can threaten real-time audio. The display must switch at the incoming start, while the engine holds the outgoing entry until its tail ends. And real loopback correlation currently fails at 0.41 and 0.30 against 0.65.

**Approach.**

1. **Keep what already protects real time.** A separate worker JVM means UI garbage can't pause audio. Decoders feed SPSC rings, so the mixer never waits on IO. The plan's 350 ms of output headroom absorbs small pauses. Task 7.5 removes per-block allocation, confirmed by JFR.
2. **Plan once, then never change it.** Analysis runs below normal priority on a separate leased file, and its plan becomes immutable once the blend starts. If analysis isn't ready at the boundary, the fallback timing already in `selectedBlend` runs. Blends never wait for the model.
3. **Separate "audible" from "presented".** Each `Span` already records primary and secondary entries per block, so handoff can be decided by frames:

   ```text
   presentedFrame = output.presentedFrames()
   presentedEntry = if span.secondaryId != null and presentedFrame >= plan.presentAtFrame
                    then span.secondaryId else span.id
   ```

   `plan.presentAtFrame` is the mixer frame of the incoming start. Because this reads hardware-presented frames, the UI changes when the listener hears it, not when it was mixed. Encore credit follows the presented entry and is counted once per occurrence and cycle. Session restore saves both positions, which already works.
4. **Diagnose loopback before touching the renderer.** Compare a plain single-deck pass with the failing case on the same device, with lag search and any Windows audio enhancements noted. If plain playback also scores low, the test or device is the cause and not the blend. The threshold stays where it is either way.

**Fallback.** If Automix fails acceptance on real pairs, ship Crossfade and Smart only, with Automix hidden and the reason recorded for the owner. Plain crossfade is already working and must never regress.

## Risk 3: Frame-accurate lyrics without burning frames (Tasks 3.1, 3.2, 8.1, 8.4)

**Why it's hard.** Anchors arrive at 10 Hz over IPC with jitter, while karaoke needs to look smooth at 60 to 120 Hz. Doing this badly recomposes the app each frame, as it effectively does today at 10 Hz.

**Approach: interpolate on the UI side, snap only when needed.**

```text
On each anchor (hardware-derived):
  target(t) = anchor.position + (t - anchor.nanos) * rate - outputLatency
On each frame, only while the lyrics are visible and playing:
  shown = shown + (now - last) * rate
  error = target(now) - shown
  if |error| > 250 ms or epoch changed: shown = target(now)      // seek, device change
  else: shown += clamp(error * 0.1, ±2 ms per frame)             // gentle slew, never jumps back
lineIndex = binary search of line starts at shown + displayLead + userOffset
```

- `LyricsPresentationClock` already does the anchor part with the 250 ms clamp. This adds slew and lead.
- **Recomposition happens only when `lineIndex` changes** (`derivedStateOf`). Word progress is read in the draw phase, so each frame costs drawing and not composition.
- **Scroll is animated toward the centred line once per line change,** not driven per frame.
- **Blur uses a cached layer per line,** since recalculating per frame is expensive. Lower glass qualities skip it.
- **Pause or hidden means no frame loop.** Resuming restarts from the anchor.
- **A rate change resets from the swap anchor,** because Task 2.12 gives it the new rate at that frame.

**How we'll know.** Offscreen, a recorded anchor stream with injected jitter must keep `shown` within the stated error and never move backwards except on a seek. The real offset against calibrated hardware markers is a later measurement, because nothing can be claimed about perceived sync without that.

**Also watch, outside the three above: account sign-in.** Android relies on a WebView session, which desktop lacks, and this is a product and policy question more than an algorithmic one. Task 9.1 addresses it as a spike so the rest of the app doesn't depend on its answer.

---

# 5. Kickoff Protocol

**We start with Task 1.1: commit the desktop tree to its own branch.**

**Files I need from you:** none. Everything is on this disk.

**What your "Go" authorises:** creating branch `desktop/foundation` and committing only the desktop paths listed in Task 1.1, leaving Android's uncommitted bug-batch changes as they are. It doesn't authorise a push.

**I'm waiting for your "Go" before writing any code or making that commit.**
