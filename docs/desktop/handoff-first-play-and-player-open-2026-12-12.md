# Handoff: first song play and first player open (Riff for Windows), 12 December 2026

For the next agent continuing this work. It follows [the 11 December start-up handoff](handoff-first-visit-and-startup-2026-12-11.md).

## Where things are

- **Worktree:** `C:\Volume D\Riff\.claude\worktrees\riff-windows-perf-bottlenecks-9bd3ce`
- **Branch:** `nova/desktop-player-controls`, local only. It was cut from `nova/riff-windows-perf-bottlenecks-9bd3ce`.
- **Push and merge:** nothing is pushed or merged. Both need the owner's word.
- **Working tree:** clean apart from this handoff.

### What the owner asked

1. "startup time for opening the app for the first time is still a little too much, and starting a song for the first time, opening the player for the first time is also pretty poor. try to fix them"
2. "if you could bring down time to play the song to sub 1.5 seconds, that would be great"
3. "song is great now, just focus on making the player even smoother"

| Item | State |
|---|---|
| First play of a new song | **Done**, accepted by the owner ("song is great now") |
| First player open | **In progress.** The latest change (9dfb7960) is not measured yet; the owner said "Not now" to the test launch. |
| First close's missing animation | The owner reported it once; it played normally in the next run. |
| Cold first launch (no class archive) | Not worked on. It needs an installer decision; see Open items. |

## Commits for this task

The earlier commits on the branch (96f23f00, 817a6238 and 40a0aba9: Theater, title strip, skip numbers, stall hold) are approved player work.

| Commit | What it does |
|---|---|
| 225015d2 | Start-up look-ahead of the restored song. The player warm-up comes first in `ScreenWarmup`. Adds the logs `RIFF_FIRST_PLAY`, `RIFF_FIRST_OPEN` and `RIFF_SONG_OPEN`. Audio protocol 2.27 adds the `LookAhead` command (tag `0x31`). The account shortcut's signed-out hold is kept on disk for 12 h. |
| f08ddb19 | An account song already on disk opens from there, before any account lookup. Before, a cached song waited 9 s on the account's failing lookup. |
| 634481f7 | The start-up look-ahead runs even when the restored song is on disk, so the session's first lookup (the player script, cold code: 8.7 s) is paid at start-up. `RIFF_STREAM_LOOKUP` logs `cipher_ms` and `total_ms`. |
| 11c60c5b | A faint (1/255 opacity) start-up draw of the player. **Superseded by 9dfb7960.** |
| f3587bbe | A song the pointer rests on for 250 ms, or presses, is looked up ahead, once per song per 10 minutes. A look-ahead also asks the media server for one byte, so the open finds the connection pooled (`RIFF_MEDIA_PRECONNECT`). The start-up draw also flies back out. Adds the `player-close` log. `ActorNonBlockingTest` allows the worker's 5th `runBlocking`. |
| 9dfb7960 | The start-up draw (`RiffPlayerGhost`, in `ui/screens/FullPlayer.kt`) runs at full opacity, **under** the shell's opaque black fill. `RiffShellSurface(under = …)` draws it first, then the black fill, which also swallows stray pointers, then the backdrop. It also adds the `ghost` and `player-2` logs and the lock-holder and drawing-thread capture. **Not yet measured.** |

### Main files

| Area | Files (under `desktop/src/main/kotlin/com/musicglass/desktop/`) |
|---|---|
| Audio worker | `AudioWorkerMain.kt`, `DesktopAudioRuntime.kt`, `DesktopProvider.kt` (`lookAhead`, `preconnectMedia`, `openCached`), `AudioContract.kt`, `AudioIpcTransport.kt` |
| Host | `host/HostContext.kt` (`lookAheadRestoredSong`, `prepareSong`), `DesktopHost.kt` (`prepareSong`), `ui/SongActions.kt` (hover in `RiffSongContextMenu`) |
| Player | `ui/screens/FullPlayer.kt` (`RiffPlayerHost`, `RiffPlayerGhost`, `PlayerGhostDraw`), `ui/theme/ShellBackdrop.kt`, `Main.kt` |
| Tracing | `StartupTrace.kt` (`FirstPlayTrace`, `FirstOpenTrace`) |

## Measurements

The machine was busy throughout: other programs used 60–90% of the processor. The numbers are what the owner felt, not clean benchmarks.

### First play of a new song

| Run | First play | Where the time went |
|---|---|---|
| Before | 9.8 s | 9.0 s on a failing account lookup, for a song already on disk |
| After f08ddb19 and 634481f7 | 2.1 s | lookup 0.44 s, then the first 32 KB 1.1 s |
| After f3587bbe | **1.34 s** | A click after the hover's lookup and connection finished started in about 0.2 s. A click before they finished took 0.9–1.4 s. |

### First player open

Log lines have the form `RIFF_FIRST_OPEN <name> n= max= gaps=`. A gap over 50 ms is written `wall/cpu/gc`, in milliseconds.

| Run | First open | Notes |
|---|---|---|
| Before | frames 56–112 ms, one 586 ms at the end | |
| With the faint draw (11c60c5b) | similar | 427–842 ms at the settle in several runs |
| Last run, faint draw | first open: 105, 223, 182 and 842 ms frames | The faint draw itself ran at 90–470 ms a frame. |
| Last run, second open | **20–40 ms a frame**, slowest 136 ms | |
| Last run, first close | smooth, slowest 159 ms | |

### What the capture showed (`RIFF_STARTUP_SAMPLER=1`)

- **The graphics card is the cost.** In every slow frame the UI thread is idle or nearly so. The drawing thread `skiko-dispatcher-to-block-on` is in `Direct3DContextHandler.flush`, meaning the GPU is executing.
- **Two frames are the worst:** the settle at the end of the open (`settled` turns true) and the start of the close (`settled` turns false).
- **It is a first-time cost:** the second open has none of it.
- **Why the faint draw missed (my reasoning, not proven):** an `alpha < 1` `graphicsLayer` renders into an offscreen layer, so the first-time GPU work, most likely Direct3D pipeline creation, was done for that target and not for the window. 9dfb7960 tests this.
- **Minor:** `EventQueueMonitor-ComponentEvtDispatch` (Java Access Bridge accessibility) sometimes holds the AWT tree lock on mouse moves, which blocks `getLocationOnScreen`. It is a few samples per slow frame. Don't disable accessibility for it.
- **Overlap with the page warm-up:** the start-up draw overlapped `RiffScreenWarmup`, which held `TurntableBitmapCache` and snapshot locks briefly. Consider starting the draw after the warm-up's pages.

## Next steps

1. **Measure 9dfb7960. Ask the owner first: every visible launch needs a yes.**
   1. Run [`scripts/timed-launch.sh`](scripts/timed-launch.sh) once with a name, for example `cache7`. It closes itself and rebuilds the class archive; it's needed whenever the jars changed.
   2. Open the app with `RIFF_STARTUP_SAMPLER=1`. It's the same `:desktop:run` command as in the script, run in the background without the close step.
   3. Wait for `RIFF_PLAYER_GHOST done` in the log, then ask the owner to open and close the player twice and close the app.
   4. Read `RIFF_FIRST_OPEN ghost / player / player-close / player-2` and the `RIFF_FIRST_OPEN_SLOW` blocks (`wait`, `draw`).
2. **If the first open is now close to the second, you're done.** Remove the extra diagnostics only if the owner wants them gone. They print only with the sampler on, except the one-line `RIFF_FIRST_OPEN` summaries.
3. **If it still stalls at the settle,** find what is drawn for the first time when `settled` flips. Candidates:
   - In `RiffFullPlayer` the `settled` flag switches the turntable to `animating = false`: the label raster, the vinyl and the `live` assembly.
   - It also switches the title marquee (`basicMarquee`).
   - The artwork `graphicsLayer` drops its rounded `clip` at `t ≥ 0.995`.

   Make sure the start-up draw really reaches those states: it needs enough frames at `t = 1` (hold longer, say 1 s), and the turntable label must be ready before the draw flies out.
4. **Check that the hidden draw is truly invisible,** including during the shell backdrop's cover crossfade. The black fill sits under `ShellBackdrop`, and the backdrop's Glow path starts with its own opaque black.

## Open items for the owner (not done)

- **Cold first launch** with no class archive takes 46–68 s here; with the archive it takes 5–10 s. The packaged app builds `riff-app.jsa` on its first graceful close (`-XX:+AutoCreateSharedArchive`). Shipping a pre-built archive in the MSI is an installer change. It needs the owner's decision, and an upgrade and uninstall test (see the 1 December data-loss fix). The image also can't be built offline here.
- **Pushing or merging** `nova/riff-windows-perf-bottlenecks-9bd3ce`, `nova/desktop-player-controls` and `nova/funny-cohen-d2702c`.
- **Archive cleanup on uninstall:** the WiX uninstall step doesn't remove `riff-app.jsa`.

## Rules that apply

- **Visible launches:** ask before every visible launch. Never click, focus or automate inside the app window; the owner does the clicking. Close only the processes you started, and close them gracefully.
- **Tests:** focused tests only, no `verify.py` lane (owner: "dont run lane after this, just focused tests"). Quote `--tests` filters and name classes in full, then check the result XMLs in `desktop/build/test-results/test/`.
- **Commits and account:** commit locally only. Nothing that pushes, publishes or writes to the owner's YouTube Music account. Sound needs a yes.
- **Design:** no glass on the desktop app, and no artifacts for design work. Claude alone edits the desktop UI.
- **Build environment:** always `--offline -PriffDesktop=true`, with these settings:
  ```
  JAVA_HOME="C:/Volume D/Riff/.toolchain/jdk-21.0.12.1+1"
  GRADLE_USER_HOME="C:/Volume D/Riff/.toolchain/gradle-user-home"
  ANDROID_HOME="C:/Volume D/Riff/.toolchain/sdk"
  ```
  Compile with `:desktop:compileKotlin`. Run with `:desktop:run -x buildDesktopNative -x buildWindowsNative -x buildWebView2Native`.

### Tests that cover this work

`AccountAudioShortcutTest`, `AccountAudioTest`, `ActorNonBlockingTest`, `AudioEngineContractTest`, `PhaseOneProtocolSafetyTest`, `PlaybackStartupSpeedTest`, `StreamingPolicyTest`, `WaveDAudioWorkerHardeningTest`, `ScreenWarmupTest`, `StartupSpeedPiecesTest`, `PlayerMorphTest`, `AccountWriteUiTest`, `AuditBatchOneTest`, `ScreenAcceptanceRound2Test`, `DesignLintTest` and `DesktopStartupAndArtworkTest`. All passed at 9dfb7960.
