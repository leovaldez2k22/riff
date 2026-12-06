# Handover: desktop lag fixes 1–7 (27 November 2026)

Work stopped at the owner's request partway through. Nothing in this file has been committed. Read the root `CLAUDE.md`, the desktop `PLAN.md` and the memory index before starting.

## Where things stand

- Worktree: `C:\Volume D\Riff\.claude\worktrees\desktop`, branch `codex/desktop`. The last commit is `c469cb18` (Automix recorded test pair).
- Desktop 0.40.0 owner checks finished this session: signed-in checks (podcast chip fix `1c16b2c2`), Wi-Fi sync (the owner skipped re-testing, `bb5092f1`), radio stops at 80 (`edeec092`), and the Automix recorded pick (`c469cb18`).
- What's left: lag and memory fixes 1–7 (in progress, described below), then recording the before/after numbers in the docs, then the release candidate (desktop `PLAN.md` Task 11.9).

## The owner's choice: "Fixes 1–7"

These come from a diagnosis that merged Claude's measurements with the GPT and Gemini notes the owner pasted.

| # | Fix | State |
|---|-----|-------|
| 1 | Stop redraw churn. Idle did not reproduce (0 fps, 0 % GPU); while playing it measured 10 fps, about 9 % GPU and about 40 % of a core. Fix: only redraw the timeline and dock time once per second, and the bar fill per pixel. | **Edited, not compiled or tested** |
| 2 | Cover colour step about 25 % CPU (`dominantArtworkRgb` on boxed lists). Rewrite on primitive arrays; raise cover slots from 2 to 4. | Palette **edited, not compiled**; slots change is in the partial edit below |
| 3 | Cover cache stores the original JPEG instead of a PNG (median PNG 364 KB, so only 285 covers fit in 100 MB). | **Partly applied; the file does not compile.** See below |
| 4 | Pages show the saved copy first and refresh in the background (`ProviderCommands.browse` is network-first and reads `CatalogCacheRepository` only on error). Podcasts "For you" reuses the Home feed that is already loaded (`DesktopProvider.podcastSections` fetches the whole Home, then the filter). | Not started |
| 5 | Home builds only the shelves on screen: split the single `item(key="home-feed")` in `HomeStage.kt` (around line 76) into one lazy item per shelf. `ProviderTile.kt:80` calls `rememberSurfaceBackdrops(1)` for every tile; create it only while hovered. | Not started |
| 6 | Stop whole-screen rebuilds. `DesktopWorkspace.kt` (around lines 148–152) builds `HomeScreenState(...)` and `notInterestedEntries.mapTo(HashSet())` on every recomposition, so wrap them in `remember`. `Main.kt:80` and `PlayerBar.kt:91` and `:318` collect the whole `host.state`; read narrow derived state instead. | Not started |
| 7 | Add `jvmArgs("-Xmx768m", "-XX:G1PeriodicGCInterval=…")` (give memory back) to `compose.desktop.application` in `desktop/build.gradle.kts`. Change `os/SingleInstance.kt` (lines 27–37) from `Thread.sleep(10)` to 250 ms. | Not started |

Not chosen, so ask the owner before doing either:

- **#8, lighter glass on chips and tiles.** It changes the look, so it needs a before/after shown to the owner.
- **#9, animation speed.** It is the owner's call; "Quick" already exists in Settings.

The audio worker's heap cap is also excluded. It touches the soaked audio path and would need an 8-hour soak, which the owner declined.

## Uncommitted changes, file by file

1. **`ui/shell/PlayerTimeline.kt`**
   - Position is quantised to whole seconds: `derivedStateOf { position.value / 1000L * 1000L }`.
   - The played width is a separate `derivedStateOf` in pixels, using `barWidthPx` from `onSizeChanged` on the Canvas.
   - Keyboard seeks read `position.value` directly.
2. **`ui/shell/PlayerBar.kt`** (`BarTime`): the same once-per-second quantisation.
3. **`ShellRecompositionTest.kt`**: after the existing 100 one-second ticks it adds 9 sub-second ticks (100 100 to 100 900 ms) and asserts that no region recomposes.
4. **`ArtworkPalette.kt`**: `dominantArtworkRgb` is rewritten on IntArray/DoubleArray.
   - The algorithm and arithmetic order are the same as before: farthest-point start with strict `>`, 10 k-means rounds with first-minimum strict `<`, and distances summed as `0.0+(d0*d0).toDouble()+…`.
   - The hue grouping code is unchanged.
5. **New `ArtworkPaletteSpeedTest.kt`**
   - Compares the new code with `oldDominantArtworkRgb` (the HEAD copy, pasted at the end of the test file) on 203 pictures, which must give identical output.
   - Asserts the step takes under 25 ms per cover.
6. **`ArtworkRepository.kt`: half-applied, and it does not compile yet.** A Python patch stopped on an assertion after these parts had gone in:
   - `limitedParallelism(4)`, with a comment.
   - `ingest` sets `keepOriginal` (a JPEG with subsample 1) and writes `$digest.jpg`, either the original bytes or `writeCoverJpeg(opaque, …)`.
   - `metadata()` accepts `$key.jpg` or falls back to `$key.png`.
   - `exportForSession` copies a PNG as before and converts a JPEG to PNG for SMTC.
   - `invalidate()` deletes both `.png` and `.jpg`.

   **Still to do in this file:**
   - Line 225, the `evictDisk` filter: change `Regex("[0-9a-f]{64}\\.png")` to `Regex("[0-9a-f]{64}\\.(png|jpg)")`. The patch failed on this line because of the backslash escaping in the search string.
   - Line 234, `clear()`: add `||file.name.endsWith(".jpg")`.
   - Add the helper after `private const val MAX_URL_REFS=4096`:
     ```kotlin
     /** A cover saved as JPEG at quality 0.92: no visible loss at the sizes Riff draws, a tenth of a PNG's size. */
     private fun writeCoverJpeg(image:BufferedImage,target:File){
         val writer=ImageIO.getImageWritersByFormatName("jpeg").next()
         try{ImageIO.createImageOutputStream(target).use{out->writer.output=out
             val param=writer.defaultWriteParam.apply{compressionMode=javax.imageio.ImageWriteParam.MODE_EXPLICIT;compressionQuality=.92f}
             writer.write(null,javax.imageio.IIOImage(image,null,null),param)}}finally{writer.dispose()}
     }
     ```

   **Check the other places that use covers:**
   - `M4aExport.kt:94` already accepts jpeg.
   - `M4aExportController.kt:39` uses `metadata(...).path`, so it is fine.
   - `StorageSettingsCard.kt:36` clears every file in the cover-art folder, so it is fine.
   - Look for any test that expects a `.png` path.

## Next steps

1. Finish `ArtworkRepository.kt`, then compile:
   ```
   cd "/c/Volume D/Riff/.claude/worktrees/desktop" && export JAVA_HOME="/c/Volume D/Riff/.toolchain/jdk-21.0.12.1+1" GRADLE_USER_HOME="/c/Volume D/Riff/.toolchain/gradle-user-home" ANDROID_HOME="/c/Volume D/Riff/.toolchain/sdk"; ./gradlew.bat -PriffDesktop=true -Dorg.gradle.workers.max=2 :desktop:test --tests 'com.musicglass.desktop.ShellRecompositionTest' --offline --console=plain -q
   ```
   - Also run `ArtworkPaletteSpeedTest`, `PaletteParityTest`, `RenderingContractTest`, the artwork repository tests and the HomeStage, Podcasts and SignedInFeed tests.
   - The results are in `desktop/build/test-results/test/*.xml`.
   - Quote the `--tests` filters, because unquoted globs expand in Git Bash.
2. Commit each fix group locally, staging files by name. End each commit message with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
3. Do fixes 4–7, then commit.
4. Measure before and after with Riff running via `:desktop:run`:
   - Start it with `JAVA_TOOL_OPTIONS="-Dskiko.fps.enabled=true -Dskiko.fps.periodSeconds=5"`.
   - For GPU, use the `\GPU Engine(*)\Utilization Percentage` counter filtered by pid.
   - For CPU, use `jcmd <pid> JFR.start settings=profile`, then `JFR.dump`, then `jfr print --events jdk.ExecutionSample`.
   - For memory, use `jcmd GC.heap_info`.
   - Baseline: idle 0 fps and 0 % GPU; playing 10 fps, about 9 % GPU and about 40 % of a core; the UI used about 1 GB private memory (heap 350–574 MB committed); the worker 384 MB.
   - Record the results in `docs/unfinished-acceptance.md` and `PLAN.md`.
5. Then the release candidate (Task 11.9).

Still unexplained: DefaultExecutor timer churn (about 11 % of samples), and an earlier idle reading of 44 % GPU that did not reproduce.

## Rules that still apply (owner)

- Local commits only: never push or publish. No YouTube Music, ListenBrainz or Last.fm writes. Never enter passwords or sign in.
- Never edit `app/`.
- Never `git add -A`, never a bare `git stash`, never commit `local-fonts/`.
- Never `gradlew --stop`. Never kill java, python, bash or adb broadly. Never bind port 8765.
- One build at a time with `-Dorg.gradle.workers.max=2`. Close Riff before compiling. Don't edit the source while a lane runs.
- Don't touch the soaked audio playback path.
- Tests must never switch the real Windows default output to a different device.
- No new network host or library without asking. Never install an MSI.
- Keep the volume low, and never tap the full player's volume slider blindly.
- Never re-propose the Wi-Fi sync cross-device checks for 0.40.0.
- Only record a check as passed when it was actually seen.

Other open items noted earlier:

- The lyrics view has no play/pause.
- The Songs table check.
- Downloaded-lyrics checks 305–307.
- NVDA headings.
- The queue refresh check.
- The Premium half.
- Live streams after 0.40.0.
