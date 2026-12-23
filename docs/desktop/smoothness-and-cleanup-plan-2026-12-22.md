# Riff for Windows: smoothness and cleanup, full change list

22 December 2026, seven more passes added the same day (sections G, H, J, K, L, M and N). It began as a review. **Fixing started on 22 December: 134 of the original 139 problems, and ten of the twelve found on 23 December (section O), are done.** The dead code (section E) went on 23 December too. What is left is mainly the guards (section F). See [Progress](#progress).

Paths are under `desktop/src/main/kotlin/com/musicglass/desktop/` unless they start with `docs/` or `desktop/`.

## Progress

First batch, 22 December, on branch `fix/desktop-list-1`. Not released.

| Item | What was done | How it was checked |
|---|---|---|
| N1 | A skip that arrives while another is running only updates the target. Skipping never turns "should be playing" off. | Same test as before: queue reloads went from 6–11 to 0, and the music came back within 0.3 s every time |
| N2, N9 | A folder that cannot be read is skipped, named in the list of problems, and its songs are kept. Watched folders are looked up directly. | New test with a locked folder. Watching 4,000 folders: 0.6 s instead of about 3 s at first, 0.3 s instead of 2.7 s after that. Scanning is as fast as before |
| N3 | Local albums are sorted by track number, then title. Disc numbers followed on 23 December, see below. | New test, and a 10-track album after a real scan |
| N4, M9 | Lyrics and playlist files are read as UTF-8, UTF-16 or the Windows format, whichever they are. | New test |
| N5 | A clip gets the type its sound really has. A name already taken becomes "name (2)", so nothing is replaced. This was simpler than asking, and works for every export. | New test |
| N6 | The CSV carries the UTF-8 mark, exports use "name (2)" too, and a failed save is shown. USB sticks in FAT32 or exFAT were not tried. | Existing test for the mark; the message was only compiled |
| H1, H2 | Suggestions open while you type, and a search without results says so. | Same pixel test as before |
| H3 | A pill opened by the wheel leaves the mouse alone. | Same test (6 notches, 6 steps; the first click works) and a new one |
| H4 | The song menu closes only when its song leaves the list. | Same test and a new one |
| H8, H9 | "Add to playlist" opens the playlist chooser on album pages, Downloads and This PC. | New test for all three |
| J1 | The bars move only while music plays, the main window is showing and the full player is closed. | New test: 0 frames asked for while paused, was every frame |
| J2, J8 | Time and plays come from two light queries, and "this week" counts only this week. | New test: same totals as before. With 100,000 plays, 39 ms instead of 931 ms |
| J3, J4 | A day or hour you pick is described as itself, and stays picked while music plays. The "a year ago" shelf shows only when there is something from that day. | New test, and off-screen pictures |
| K2 | A download cut off by quitting waits its turn again at the next start. | New test |
| K3 | Undo answers the notice on screen. | New test |
| K5 | A selection can include every song that can be downloaded. | Compiled only |
| L3 | Songs marked "Not interested" stay out of the radio. | New test |
| L4 | "Queue end" stops the radio from adding songs. Found on the way: a sleep choice made while a queue was still loading was lost, and is now kept. | New test |
| M2, M3 | Loading ahead keeps trying after a long drop, and renews an expired address itself. If the new address is refused too, it waits before asking again. | Three new tests |
| M4 | A pick is applied at once and saved in the background, so the list stays put. | New test |
| M6 | Turning a phone's sync off or on closes its open connection; the phone reconnects with the new choice. | New test on this computer, not with a real phone |

**How this was tested.** The Gradle build still cannot run offline (see "Not done" below), so the app and its tests were compiled directly with the project's own Kotlin compiler and run without a window, sound or internet. So the Windows save windows (N5, N6) were not opened. Of 2,331 tests, 2,328 pass. The other three could not work here: two need code that the shipped app's shrinker removed, and one needs an Android library that is not on this laptop. The 12 test classes that need native parts or updater code were not run. The PR lane was not run, and the app was not opened.

### Second and third batch, 23 December

On the same branch, committed locally. Not released, and not looked at in the running app.

- **Second batch:** A1–A10, B, C1–C5, D1–D4, D8, D9, D11, D12, G, the rest of H, J, K, L and M, and N except N16 and N17.
- **Third batch:** A11, D10 and the nine problems in section O.

The full run after the second batch found five more faults, all fixed in the third. It also showed that several tests still expected the old behaviour; those were updated.

- A page that takes long to build left a blank moment, because the old page faded away first. With reduced motion on, one blank frame showed on every first visit.
- A screen reader no longer read out a new notice.
- A full song cache could refuse new pieces for up to 30 seconds after a song was let go.
- Where the queue's songs come from was saved only at the first pause. It is now saved once, when it is known.
- The picture that follows the hand in the video player used a value outside the shared list.

**How this was tested.** The app and its tests now build with the project's own Gradle build. The tests ran without a window, sound or internet. In a full run on the second batch, 2,337 passed. Of the 25 that failed or ran out of time, 22 pass now on the third batch. The other three: a sync speed limit of 150 ms (the code from before the second batch is just as slow on this laptop today, 258 to 476 ms), a phone-sync test that needs the real network code, which is switched off here for safety, and a benchmark with 100,000 songs that ran out of time. A full run on the third batch, later that morning: 2,369 passed and 10 did not. Three are the same ones as before. The other seven failed or ran out of time only because the laptop was busy, and pass on a quieter run. The 11 test classes that need native parts, updater code or long timings were not run. The PR lane was not run.

### Dead code removed, 23 December

On the same branch, in two commits of their own. Not released, and not looked at in the running app.

- **Gone:** 12,800 lines of app code and 5,700 lines of tests, including 63 whole files. This covers E1, E2, E3 and most of E5, and with them C6 and the unused warm-up (D5).
- **How it was chosen:** only code that nothing in the app can reach. Most of it is also missing from the shipped 0.50.0 app, because the release build had already dropped it. So the app should look and behave as before.
- **Tests:** a test went only when the code it checked went. Tests that also covered live code were kept and trimmed.
- **Also gone:** the scroll report that every page sent to the window frame. It redrew the frame for a top fade that no longer exists.
- **The 5 MB sound-tagging model** under `desktop/models` is gone. Riff+ on Android keeps its own copy.

Kept on purpose:

- The parked updater (E6).
- About 25 small helpers that tests use to check live code.
- Leftover glass (E4) and the tidying in E7: not looked at.
- The code behind the half-working song dragging found on the way (O11).

**How this was tested.** Built with the project's Gradle build, then every test ran again without a window, sound or internet. 2,212 passed and 5 did not. Three of those pass when run alone and failed only because the laptop was busy, including the 150 ms sync limit from before. The other two cannot pass here: the phone-sync test that needs the real network code, and the benchmark with 100,000 songs, which runs out of time. The 11 test classes that need native parts, the updater or long timings were not run. No installer was built and the app was not opened.

"Sounds like this" (O10) was then taken out of the song menu at the owner's word, with the code only it used. Every test ran again: 2,203 passed and 7 did not, on a busy laptop. Four of the seven pass alone. The sync limit of 150 ms was missed this time (170 ms at best), though it passed earlier the same morning. The other two are the ones that cannot pass here.

### The last open problems, 23 December

On the same branch. Not released, and not looked at in the running app.

- **N16, artist links.** `/@artist` addresses now open the artist's page. YouTube is asked which page the name belongs to; only an artist or channel page is accepted.
- **N17, lyrics timing.** A positive `[offset:…]` now shows the words earlier, a negative one later, on Windows and on Android. That is the published rule for these files. None of 699 real files looked at on LRCLIB carried a correction, so the change is rarely felt.
- **O11, dragging songs.** The player bar takes a dragged song and adds it to the queue. The label under the pointer says so. "Added to queue" is now shown whenever a song is added.
- **O12, calm sleep queue.** It now uses the tempo and loudness Automix has already measured, and how often you play a song. With fewer than five measured songs it fills up from YouTube Music's sleep and chill searches, as the phone does. A song nobody has measured is never called calm.
- **D6, first launch.** The installer's last step now makes the quick-start file, so it is there for the first launch. It cannot be shipped inside the installer: Java refuses it when a file date or folder differs. Tried on an unpacked 0.50.0: making it took 25 to 61 s, and loading the app's classes then dropped from 14.9 s to 0.7 s. The finished step was then run in a trial copy of the current app: 49 s for a new install, 1 s when nothing had changed, and 50 s to replace the file after an update.
- **D7, Home's first draw: closed, nothing changed.** Skiko 0.150.2 offers no way to keep Direct3D's finished pipelines between runs (`DirectContext.makeDirect3D` takes no options, and its library has no such cache). The second already happens under the resting logo, and drawing the shapes sooner would move it into the start-up wave.
- **D13, memory: measured again, closed.** An off-screen run through Home, page changes and the player gave 8 collections in 36 s, against 80 to 96 in 45 s recorded earlier in the running app (not the same situation, so only a rough comparison). Much of what was left came from Java building the app's 6,148 small functions the first time each is used. They are now compiled as ordinary classes, and the same run gave 6 collections. What remains is mostly reading classes from disk, which the quick-start file avoids in the installed app. The price is a slower build: a clean one took 17 minutes against 9, with other work running both times. Not measured: a real launch with library sync, pictures and internet.

**Tests:** the full desktop run passed except for failures under load, which passed when rerun alone. Three do not pass on this laptop, as before: `WaveAHostAndSyncTest.fourHundredSyncRecords…` (223 ms against a 150 ms limit), `WifiSyncUiTest.refreshNetworkBinding…` and `LibraryIntegrationTest.fullText100k…` (it runs out of time). On Android only the five lyrics timing tests were run, outside the app's own build.

**Not checked:** the app on screen, and installing or updating with a new installer. A small trial installer was built, and its new step sits after the files are copied; it was not run.

### Opening a page for the first time (D5), 23 December

The second batch deleted the unused warm-up but did not say what was left of the pause. Riff already builds Home, Podcasts, Radio, Library and Search out of sight after it starts. The other pages were measured off screen in a fresh process, longest single frame on the first visit:

| Page | Without the quick-start file | With it (D6) | Now |
|---|---|---|---|
| Settings | 1,074 ms | 191 to 249 ms | 79 ms |
| Album | 451 ms | 113 to 118 ms | unchanged |
| Downloads | 414 ms | 39 to 52 ms | unchanged |
| History | 372 ms | 40 ms | unchanged |
| This PC | 183 ms | 77 to 87 ms | unchanged |
| Encore | 112 ms | 46 to 61 ms | unchanged |

- **Settings** is now also built out of sight, last, while Riff is idle. That work still takes one long frame (about 0.3 s on the busy laptop), only at a time when nobody is clicking or scrolling.
- **Scrolling** now puts off that idle work, as clicking already did. Before, a page could be built in the middle of a scroll.
- **Albums:** building one once out of sight with made-up songs was tried and gained nothing (98 to 119 ms either way), so it was left out.

The first column was measured while the laptop was busier, so the real gain is somewhat smaller. Drawing here is done by the processor, not the graphics chip. The numbers in the running app are not measured.

**Tests:** 2,244 passed in one run of the whole desktop suite, among them two new ones and the 100,000-song benchmark. Three failed. `PlayingBarsTest` and the 150 ms sync limit passed when rerun alone. `WifiSyncUiTest.refreshNetworkBinding…` cannot pass in the off-network runner.

### Albums with more than one disc (N3), 23 December

- **Order:** a local album now goes disc by disc, then by track number. A song that names no disc counts as disc 1. Songs with neither number come last, by title.
- **Songs already in the library:** the next scan reads again only albums in which two songs have the same track number, and only once. Likes, playlists and the date added stay.
- **Compilations:** a two-disc compilation is now joined into one album (N12). Before, its repeated track numbers kept it in pieces.
- **Library file:** the disc number is an extra column and the version number stays 19, so the released 0.50.0 can still open the library.
- **Needs a new `riff_audio.dll`:** the audio library now also passes on the disc tag. Its build tools (`.toolchain/desktop-native`) are not on this laptop, so that one changed function has not been compiled or run. With the old library Riff works as before, without disc numbers. FFmpeg gives the tag the same name in MP3, FLAC, M4A, OGG and Opus; that was checked with test files.

**Tests:** the whole desktop suite ran with five new tests: 2,249 passed, 3 failed. `RouteHostTest.accountSwitch…` passes alone. The 150 ms sync limit was missed alone too (177 ms at best), as on earlier busy runs. `WifiSyncUiTest.refreshNetworkBinding…` cannot pass in the off-network runner. The app was not opened.

### Switching between the main pages, 23 December (two causes fixed, lag not gone)

The owner reports lag between Home, Radio, Podcasts and the like. Building the page is no longer the slow part; about 80% or more of the time is drawing. Two causes were fixed on the owner's word:

- **The background fade** (`ui/kit/RedesignPageGround.kt`, from A7) painted a full-window layer on every frame. A background made of one rectangle (Radio and Podcasts) now fades by itself and looks the same. Mood pages still use the layer, because theirs is made of several.
- **Radio's red tower lamp** (`ui/screens/RadioStage.kt`) pulsed for ever, so the whole window was redrawn all the time Radio was open. It now stays lit.

| 1440 by 900, off screen, drawn by the processor | Before | After |
|---|---|---|
| One frame of a background fade (median) | 15.9 ms | 9.9 ms |
| Radio at rest | 57 redraws a second | 0 |

**Correction:** an earlier version of this section said a trial made whole page switches up to a third faster. That came from one run each. In three alternating runs each, whole switches were not measurably faster: the laptop was in use, and the runs differed by more than the change.

What is left is the pages themselves. One full drawing takes, at best, about 13 to 16 ms for Radio, 9 to 13 ms for Podcasts and 10 to 13 ms for Library, against 3 to 5 ms for Home and Search, and a switch draws two pages at once. A smooth frame takes 16 ms in all. The running app draws with the graphics chip, which is not measured, so time it there before making these pages cheaper.

New tests: a podcast background fades in evenly from top to bottom, and Radio asks for no frames once it has settled (30 of 30 with the old code). Only focused tests were run, at the owner's word; the full desktop suite waits until all features are finalized.

**Radio and Podcasts drawing (23 December, evening).** Each part of both pages was switched off in turn, on pages filled with lit windows, the episode carousel, film strip and shows. Two gradients were painted over the whole window for little:

- **Radio's side shade** is clear across the middle 76% of the window. Only its two edges are drawn now. In old and new code run by turns in one process, a full drawing went from 15.6 to 11.2 ms (faster in 16 of 16 rounds).
- **The Podcasts background** is one flat colour in its bottom 38%, now a plain rectangle. A full drawing went from 19.0 to 17.3 ms (faster in 15 of 16 rounds).

At rest, both look exactly the same, pixel for pixel, at four window sizes. While the Podcasts background fades, a few frames differ by at most 2 of 255. Whole page switches were not timed again, nothing was seen in the open app, and these are processor times, not the graphics chip's.

Shadows (Podcasts carousel 1.5 ms, shows 0.3), curtains (0.7) and brick lines (0.4) cost little and were left alone. The largest parts left are the Podcasts background, its front picture (3.4) and the Radio sky (1.9), and they are all visible.

Still open: timing page switches in the running app, E4, E7 and F, and building `riff_audio.dll` with the disc tag.

## The short version

This describes the app before the first batch.

1. **The main page switch has no fade.** A 13 December change (`57e5d569`) broke it. Pages now cut in at full brightness and hop up 22 px. The same mistake switches off the edge fade on drifting covers.
2. **Most menus, dialogs and overlays have no closing animation**, and many have no opening one either. They vanish in one frame.
3. **Where motion does run, it is slow for a desktop.** The phone's timings were copied as they are: 420 ms for a page, 700 ms to open the player, 520 ms for every cover.
4. **Most lag comes from rebuilding too much:** pages are rebuilt on every visit, the whole window redraws on each resize step, and several screens listen to every state change.
5. **About 10,700 lines (9% of the desktop UI and app source) cannot be reached in the shipped app.** Another 1,700 are the parked updater.
6. **The second pass found controls that misbehave, not just look rough** (section G). Scrolling Settings can change the volume boost, a double-click in the video player can jump minutes backwards, and the record can stop turning until you click it again.
7. **The third pass found features that do not work at all, and menu items that do something else** (section H). Search suggestions have not appeared since 9 December. The volume wheel stops after one step. "Add to playlist" on an album page saves or *un-saves* the song instead.
8. **The fourth pass found missing music and constant background work** (section J). This PC and Library show only the first 500 local songs. While music plays, Riff re-reads your whole kept history every second. While music is paused, the small "now playing" bars keep the page redrawing on every frame.
9. **The fifth pass found problems with downloads, long playlists and Undo** (section K). Every start re-reads every downloaded song in full. Quitting during a download stops that song until you restart it yourself. Undo can take back a different action from the one it names. Playlists stop at 500 songs, as This PC and Library do.
10. **The sixth pass found gaps in backups, Home, hidden songs and the sleep timer** (section L). A backup leaves out every playlist and saved song made on this PC. Home drops the rows you had scrolled to after 10 minutes. A song you hid can come back through the radio. "Queue end" keeps moving away while a radio plays. Small covers are shrunk roughly, which breaks up fine text.
11. **The seventh pass found slow song starts, stalled loading and phone sync that ignores its switch** (section M). A song you start yourself begins later as the audio cache grows, by about 0.8 s with 1,000 songs kept. After a connection drop of about 30 s, Riff stops loading ahead for the rest of that song. Picking a match in a playlist import throws you back to the top. Turning a phone's sync off does nothing until it disconnects.
12. **The eighth pass found trouble with skipping inside a song and with music kept on this PC** (section N). Holding an arrow key to skip reloads the whole queue again and again, and can leave the music stopped. Local albums do not play in track order, and a guest artist splits an album into several. One folder Windows will not let Riff read stops a music folder from being added, and stops Riff noticing new songs in every other one.

## How sure each item is

| Mark | Meaning |
|---|---|
| **Tested** | Reproduced off screen, frame by frame, using the classes in the shipped 0.50.0 app |
| **Shipped app** | Shown by what the release build's shrinker removed from the shipped app |
| **Recorded** | Measured earlier, in this repo's December performance notes |
| **Read** | Clear from the code, not run |
| **Check first** | Likely, but needs measuring before anyone changes it |

Size: **S** is one small edit, **M** is one component or several files, **L** is a piece of work with its own testing.

**Not done in the review:** the app was not launched, and no tests ran. The Gradle build fails offline because the Compose Gradle plugin (1.12.2) is missing from the local cache. Real frame times on your graphics chip are therefore still unmeasured.

---

## A. Broken or missing page transitions

| # | Where | What is wrong | Change | Size | Evidence |
|---|---|---|---|---|---|
| A1 ✓ | `ui/kit/RouteHost.kt:161` | Switching between Home, Podcasts, Radio, Library and Search does not fade. The page is at full brightness from its first drawn frame and only slides up. The `ModulateAlpha` mode applies opacity only when content is re-recorded, and a page switch does not re-record it. | Fade properly again. Try the normal mode with a short fade first. If that costs too much on the graphics chip, fade a single ground-coloured sheet over the page instead. | S | Tested |
| A2 ✓ | `ui/kit/RouteHost.kt` | Content drawn directly on such a page, outside a scrolling area, can stay **invisible** until something else redraws it. | Fixed by A1. Add a test that checks pixels, not just values. | S | Tested |
| A3 ✓ | `ui/kit/DriftField.kt:245`, `ui/screens/LibraryDriftField.kt:489` | Same mode, same fault: a drifting cover asked for 30% or 0% opacity draws at 100%. Edge fades do nothing in `DriftField`; the Library copy uses the same mode. | Use the normal mode, or multiply opacity into the cover's own drawing. Check frame cost while dragging. | S | Tested (the pattern), Read (Library) |
| A4 ✓ | `ui/screens/Turntable.kt:379`, `ui/screens/SearchStage.kt:515`, `ui/shell/DesktopStartupLogo.kt:365`, `ui/screens/FullPlayer.kt:1658,1683` | Same mode. These may be fine, because some redraw every frame or never change opacity. | Check each one, then ban the mode for animated opacity (F1). | S | Check first |
| A5 ✓ | `ui/kit/RouteHost.kt` | The old page disappears in one frame. Going from Home to Downloads shows about two empty frames, then a slow fade from the bare background. | Keep the old page drawn for the length of its exit (about 90 ms) under the new one. | M | Tested |
| A6 ✓ | `ui/kit/RouteHost.kt` | Going Back from an album to Home plays the ordinary "rise", not the reverse of the slide that opened it. | Use the travel direction for main pages too. | S | Read |
| A7 ✓ | `ui/kit/RedesignPageGround.kt` | Leaving Podcasts **flashes**. The background's shape changes at once while its colour fades, so the middle of the window doubled in brightness for about four frames (64 to 128 of 255) and the bottom went from near black to full colour. Going *to* Podcasts, the middle and bottom snap. Browse's mood background has the same code. | Keep the old and new backgrounds separately and cross-fade the two finished pictures. | M | Tested |
| A8 ✓ | `DesktopWorkspace.kt` | The Back button, side rail and player bar appear and vanish instantly, for example when a radio room or video opens. | Slide and fade them, and move the page's edge with them. | M | Read |
| A9 ✓ | `Main.kt:389-430` | Switching to the mini player resizes the window at once while its content cross-fades for 420 ms. The two never match. | Fade out, resize while hidden, fade in (about 200 ms in total). | M | Read |
| A10 ✓ | `ui/screens/FullPlayer.kt:796` | Switching between Controls, Queue and Lyrics builds the panel from nothing each time, so the heaviest frame lands at the start of the animation. | Keep the panels built after first use, then move and fade them. | M | Read |
| A11 ✓ | `ui/screens/SettingsRedesign.kt:679` | Changing category builds the whole category in one frame. | Build it lazily, or show the first screenful and fill in the rest. | M | Read |

## B. Menus, dialogs and overlays that pop

The shared pop-up has a good open and close animation. It is mostly used in a way that skips the close: `if (open) RiffGlassPopup(expanded = true)` removes it at once. In the test that was gone by the next frame; mounted correctly, the same pop-up faded out over about five frames.

| # | Where | Change | Size | Evidence |
|---|---|---|---|---|
| B1 ✓ | `ui/kit/RiffGlassDialog.kt`, `PlaylistChooser`, `OutputChooser`, `NameDialog` and about 25 callers (Library tools, Account, Collection, Downloads, full player, Settings, Library, Radio, player bar, selection bar, song actions) | Keep them mounted and pass `expanded = open`. Better, make the shared pop-up take an item that may be null, so the wrong form cannot be written. | M | Tested (the pattern) |
| B2 ✓ | Song, sort and "more" menus in `CollectionPage.kt:1602-1883`, `SeeAllStage.kt:1485,1559`, `ThisPcStage.kt:1504`, `DownloadsStage.kt:2029`, `ChartsStage.kt:910`, `HistoryStage.kt:1063` | These are raw pop-ups with no motion at all, and each page has its own copy of the rows, dividers and positioning. Replace them with one shared menu on the shared pop-up. | L | Read |
| B3 ✓ | `ui/screens/FullPlayerRedesign.kt:921` (More menu and Playback tools) | Grow it from the button and fade the dimmer. It currently appears and disappears with its dimmer. | M | Read |
| B4 ✓ | Encore close-up (`EncoreRedesign.kt:2208`), pairing dialog and device sheet (`WifiSyncRedesign.kt:1343,1536`), player device sheet (`FullPlayerRedesignPanels.kt:2136`) | Give all four one shared sheet with an open and a close. | M | Read |
| B5 ✓ | Phone banner (`RemotePhonePlayer.kt:102`), session-expired banner, launch prompt (`Main.kt:738`) | Slide and fade in and out, and move the page below smoothly. | S | Read |
| B6 ✓ | `ui/shell/PlayerBar.kt` volume pill | It is mounted inside `if (volumeOpen)`, so it has no exit. Same fix as B1. | S | Read |
| B7 ✓ | `ui/UndoNotices.kt` | A newer notice swaps its text instantly, although the comment promises a cross-fade. | S | Read |

## C. Speed and feel

**C1. Shorter timings (needs your yes: `docs/desktop/redesign-v2/RULES.md` §6 locks these numbers).** Suggested starting points, to be judged by eye:

| Motion | Now | Suggested |
|---|---|---|
| Press | 130 ms | 90 ms |
| Selection, small changes | 260 ms | 160 ms |
| Page change | 420 ms | 220 ms in, 90 ms out |
| Menus | spring | 150 ms in, 90 ms out |
| Sheets and dialogs | 450 ms | 240 ms |
| Player open / close | 700 / 600 ms | 380 / 280 ms |
| Cover arriving | 520 ms | 180 ms |
| Page background colour | 500 ms | 300 ms |

| # | Where | What is wrong | Change | Size | Evidence |
|---|---|---|---|---|---|
| C2 ✓ | `Motion.kt` | A slow start reads as lag: the test's ordinary page change showed almost nothing for its first three frames. | Use a curve that starts fast for anything arriving. | S | Tested |
| C3 ✓ | `ui/shell/PlayerBar.kt` title and cover, and `MiniPlayer.kt:213,230,284,292` | Both are keyed on the song **and** its cover. When the cover loads after the song, the title slides a second time and the cover fades twice. | Key the title on the song only, and let the cover replace itself quietly. | S | Read |
| C4 ✓ | `TrackArtwork.kt:206` | Every cover in a grid fades for 520 ms, so a new page fills in slowly and unevenly. | 180 ms, with covers already in memory shown at once (they are not today, see G9). | S | Read |
| C5 ✓ | `ui/screens/HomeStage.kt:600-700` | Speed dial dots just switch. | Animate the active dot's width. Paging by its two buttons only is a deliberate choice in the code, so it stays. | S | Read |
| C6 | Page arrival | The staggered card arrival described in the motion notes no longer exists. Its helper, `riseIn`, does nothing. | Either bring back a short one (first screenful only) or delete the helper. I would delete it. | S | Read |

## D. Lag

| # | Where | What is wrong | Change | Size | Evidence |
|---|---|---|---|---|---|
| D1 ✓ | `Main.kt:591,688` | Each step of a window resize creates a new layout for the whole workspace and re-measures all five kept pages, including the four that are hidden. | Pass the size as state read only where it is used, and measure hidden pages only when they are shown. | M | Read |
| D2 ✓ | `Main.kt:148` | The window reads the entire app state, so any change re-runs about 75 pieces of UI. | Read only the fields it needs. | M | Recorded |
| D3 ✓ | `DesktopWorkspace.kt:329,331,333,484,535` and the player host | Album, artist, now-playing, video and the dock listen to **every** state change. The dock also rebuilds the full player's state each time. | Give each one its own slice of state. | M | Read |
| D4 ✓ | Settings, This PC, Wi-Fi sync, Diagnostics, Charts, Downloads, History | They are rebuilt from nothing on every visit. Worst frames on the second visit were 254 ms for Settings and 69 to 115 ms for the others, on a busy laptop. | Split each into lazy sections. Keep the two or three most recent pages built, with a memory limit. | L | Recorded |
| D5 ✓ | `ui/shell/ScreenWarmup.kt` | The background warm-up is no longer started by anything. While it ran, it cut first-visit stalls sharply (Settings 952 to 186 ms, Search 673 to 92 ms). | Do not simply switch it back on. Prebuild likely pages while idle, one small piece per frame, then delete this file. | L | Recorded, Shipped app |
| D6 ✓ | First launch after install or update | The app starts without its prepared class file and only writes one when it first closes. On the busy laptop that meant 34 to 74 s against 8 to 12 s. | Create the file during installation or ship it in the MSI. Test the upgrade path. | M | Recorded |
| D7 ✓ | First Home draw | Creating graphics pipelines costs about 1 s. | Draw the common shapes once behind the start-up logo, and keep the graphics cache between runs if Skia allows it here. | M | Recorded, Check first |
| D8 ✓ | `ui/theme/RiffText.kt:40-41` | Every text item builds sets of 7, 4 and 4 styles just to ask whether it is a heading. | Make the sets fixed values. | S | Read |
| D9 ✓ | `ui/screens/ArtistPage.kt:1855`, `ui/kit/RedesignMediaBlocks.kt:63`, `ui/player/VideoLoading.kt:144`, `ui/shell/RiffRail.kt` | Spinning disc, playing bars, video spinner and rail tint re-run their UI code on every frame. | Read the moving value only while drawing. | S | Read |
| D10 ✓ | `ui/theme/ShellBackdrop.kt` | The full-window glow is drawn, and refreshed about once a second, even under pages with their own solid background. | Skip it when it is covered. | S | Read |
| D11 ✓ | `ui/kit/RouteHost.kt` `keptPageContent` | Every state change compares lists for each hidden page. | Compare a version number per feed. | S | Read |
| D12 ✓ | `ui/shell/RiffRail.kt` | The highlight changes its layout size on every frame as it glides. | Scale and move it while drawing. | S | Read |
| D13 ✓ | Memory | About 80 to 96 garbage collections in 45 s were recorded. | Re-measure after D1 to D3 and D8, then look at what remains. | M | Recorded |

## E. Dead code

**Done on 23 December, except E4, E6 and E7.** See [Progress](#progress). What follows is the original finding.

**How it was counted.** The release build removes anything the app cannot reach, so I compared every top-level declaration in the source with the shipped `desktop.jar`. Constants that the compiler copies in place were left out. The figure is a floor: unused parameters and unused methods inside live classes are not counted.

| Group | Lines |
|---|---|
| Unreachable app code | about 10,700 in 448 declarations |
| Files at least 60% unreachable | 35 |
| Parked updater (separate decision) | about 1,700 |
| Desktop source, for scale | 119,092 in 487 files |

### E1. Screens replaced by the redesign: delete

| File | Unreachable / total | Replaced by |
|---|---|---|
| `ui/player/VideoPlayerRedesign.kt` and `ui/theme/RiffRedesignVideoTokens.kt` | 1,516 / 1,654 and 365 / 378 | `EpisodePlayerRedesign` |
| `ui/player/QueuePanel.kt`, `ui/player/PlayerPanels.kt` | 651 / 816, 278 / 356 | Full player redesign panels |
| `ui/screens/HeapPhysics.kt`, `EncorePage.kt`, `DesktopEncore.kt`, `DesktopEncoreStories.kt` | 629, 565, 260, 264 | `EncoreRedesign` |
| `ui/screens/SettingsStage.kt`, `SettingsHome.kt` | 562 / 724, 263 / 380 | `SettingsRedesign` |
| `ui/screens/WifiSyncStage.kt` | 375 / 453 | `WifiSyncRedesign` |
| `NavigationSidebar.kt`, `WorkspaceDivider.kt` | 269 / 338, 104 / 135 | `RiffRail` |
| `ui/screens/SearchDropDown.kt`, `SearchInput.kt` | 156 / 216, 98 / 146 | `SearchStage` |
| `ui/screens/LibraryTable.kt`, `LibraryTables.kt`, `LibraryCollections.kt`, `LibraryTiles.kt` | 137, 105, 73, 52 | `LibraryStage`. **Fix J6 and K4 first:** `LibraryTable` holds the only code that shows more than 500 local songs |
| `PhoneLyricsStage`, `CatalogPage`, `ImmersiveCollection`, `SpeedDial`, `AccountLibraryStage`, `SelectionHistoryStage`, `PublicFeedStage`, `ArtworkDeck` | 97, 91, 41, 33, 27, 22, 20, 18 | Current pages |

Some of these files still hold a few live helpers. Move those out first, then delete the file.

### E2. Unused parts of live files: trim

- `ui/kit/RedesignControls.kt` (511 of 966 lines): the old dialog, tile and sort-menu set.
- `ui/kit/RedesignMediaBlocks.kt` (165), `RedesignShellBlocks.kt` (142), `ScreenComponents.kt` (127).
- `ui/screens/FullPlayer.kt` (156), `FullPlayerBackdrop.kt` (about 56), `LibraryTools.kt` (71, after J6, K4 and K11), `SearchStage.kt` (50).
- `ui/kit/RiffStates.kt` (68). `RiffPageState` is also wrong: both sides of its cross-fade draw the new content.

### E3. Helpers that do nothing: remove with their callers

`riseIn`, `riffHover`, `rememberHoverWash`, `riffEdgeFade`, the whole `ReportPageScrolled` / `PageScrollHost` chain, the `readPage` parameters, and the unused hover options. No hover glow comes back; this only removes the empty shell.

### E4. Leftover glass

Glass was dropped on 10 December, but its plumbing remains: `KyantGlass.kt`, the backdrop sources, `LiquidTabLens` and the `backdrop-desktop` library. First check whether the glass settings on screen still change anything. If they do not, remove them too.

### E5. Finished code that was never connected: your decision

| Code | Lines | Note |
|---|---|---|
| Song mood analysis (`automix/SongEmbedding.kt`) | 173 | Its 5 MB model sits in the repo and is not shipped |
| Word-level lyric alignment (`lyrics/LyricAligner.kt`) | 209 | |
| Artwork pulse (`audio/ArtworkPulse.kt`) | 166 | |
| `DesktopAudioCache.kt`, `DesktopStreamResolver.kt` | 218, 111 | Older playback paths |
| Vocal-aware blending (`BlendStems.kt`, `VocalClarity.kt`) | 79, 31 | Sing itself is live; keep its model |
| Natural sleep fade (`SleepQueue.kt`) | 39 | |

My suggestion is to delete all of it. Git keeps the history.

### E6. Parked updater

About 1,700 lines, kept on purpose while in-app updates are off. Leave it if updates are planned. If not, it goes too.

### E7. Tidying

- Merge the duplicate design-number files: 37 token files, 7,812 lines, with old and redesign versions side by side.
- Move test-only "gallery" overrides (15 files) and tracing out of the shipped screens.
- Delete or rewrite tests that only cover removed code. About half of the unreachable code is mentioned by a test, which is why it looks used.
- Split the largest screens as they are touched. Nine files are over 1,900 lines.
- Mark `docs/desktop/phase4-motion-audit.md` as out of date. It lists motions as done that no longer exist.

## G. Second pass: controls that misbehave

These came from looking for four patterns: handlers that keep old values, two handlers acting on one wheel turn, motion that starts from the wrong place, and state that gets stuck.

### Reproduced with the shipped app's code

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| G1 ✓ | `ui/kit/RiffSmoothScroll.kt:237` with `ui/screens/SettingsRedesign.kt:2060`, `ui/kit/RiffInputs.kt:89` | **Scrolling a page changes any slider under the pointer.** One wheel notch scrolled the page 102 px *and* moved the slider by a step (Boost level went from the middle to 45%). It affects Boost level and Blend length in Settings. The podcast time ruler (`PodcastsStage.kt:1236`) has the same code. | Let only one of them act. The page should win for ordinary sliders; the ruler needs a way to claim the wheel, because you asked for its five-minute steps. | M |
| G2 ✓ | `ui/player/FullScreenPlayer.kt:169` | **A double-click skip can jump back minutes.** The handler keeps the position from when the pointer first moved over the picture. At 6:00, after watching from 1:00, "forward 30" went to **1:30**. The arrow key correctly went to 6:30. | Read the current position when the click happens. | S |
| G3 ✓ | `ui/screens/Turntable.kt:271` | **The record can stop turning for good.** If you are dragging it when play, like, the song or its sections change, the drag never ends. The music carries on with a frozen record until you click it again. | End the drag when the handler restarts, and stop restarting it for likes and section data. | S |
| G4 ✓ | `ui/UndoNotices.kt:39` | **A notice can stay on screen for good.** If the same words arrive while the pill is leaving ("Added to queue" twice), it never leaves; it was still there after 9 s. If they arrive while it is showing, the second one gets only what is left of the first one's time (1 s instead of 4 s). | Give every notice its own number and time that, not its words. | S |
| G5 ✓ | `ui/shell/PlayerTimeline.kt:83` | **The seek thumb jumps to the far left when you let go.** Released at 80%, it was drawn at 0% for about 8 frames while it faded. This is on the player bar and the full player. | Keep the last position while it fades. | S |
| G6 ✓ | `ui/glass/LiquidSegmented.kt:57` | **The highlight slides in from the first option** every time a segmented control appears. With the third option chosen, it took about 12 frames to get there. Settings does this on every category visit. | Start on the chosen option. | S |
| G7 ✓ | `ui/kit/DriftField.kt:93` | **The wheel leaves drifting covers off centre.** Each notch jumps 18 dp in a single frame, and nothing brings a cover back to the middle afterwards. After five notches it rested 59 dp off. Library uses the same code. | Glide between notches, then settle on the nearest cover shortly after the last one. | S |
| G8 ✓ | `ui/shell/RiffRail.kt:208,348`, `ui/kit/RiffButtons.kt:47,125,137` | **Tab has to be pressed twice** for every side rail item and every standard button, because each one is two focus stops. | Remove the extra `.focusable()`. | S |
| G9 ✓ | `TrackArtwork.kt:57-118` | **Covers already in memory still go blank.** When the song changes in place, the cover is empty for about 4 frames and then takes about 0.6 s to fade in. When a song's own cover is saved to the cache, it blinks off for one frame. | Use the picture in memory on the same frame, and hold the old one until the new one is ready. | S |

### Clear from the code, not run

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| G10 ✓ | `ui/screens/PodcastsStage.kt:671` | Dragging the podcast stage moves one episode, then sticks: later drags count from the first episode, not the current one. It is the same fault as G2. The cards also do not follow the pointer. | Read the current episode, and move the cards with the drag. | M |
| G11 ✓ | `ui/screens/ArtistPage.kt:1055,1091` | Turning a record over removes all the other sleeves in one frame, and they pop back on return. Arrow keys change the panel's content while it is closing. If Albums and Singles have the same number of records, dragging stops working after you switch. | Fade the sleeves, hold the content until the panel has gone, and restart the handler per shelf. | M |
| G12 ✓ | `ui/player/FullScreenPlayer.kt:428` | If chapters load while you are dragging the video timeline, the drag never ends. The time freezes and the controls stop hiding. | Always end the drag when the handler stops. | S |
| G13 ✓ | `ui/screens/HomeStage.kt:619` | Pinning or unpinning jumps the speed dial back to page 1 when the number of pages changes. A shorter last page also moves everything below it, including the button under the pointer. | Keep the page number, and keep the height fixed. | S |
| G14 ✓ | `ui/screens/FullPlayer.kt:1435` | With the player open, going from a song to an episode or a radio station is a hard cut. | Cross-fade the two players. | M |
| G15 ✓ | `ui/screens/FullPlayer.kt:1348` | The page behind is still drawn under the radio and episode players. Only the song player switches it off. | Do the same for all three once they are fully open. | S |
| G16 ✓ | `ui/screens/FullPlayerRedesignPanels.kt:1478` | A dropped queue row returns to its old place until the new order arrives. For a phone's queue, that is a round trip over Wi-Fi. | Show the new order at once, and undo it only if the change fails. | M |
| G17 ✓ | `ui/screens/FullPlayerRedesignPanels.kt:590` | The dots for an instrumental part appear and disappear in one frame, which shifts every lyric line below. | Animate the row's height. | S |
| G18 ✓ | `ui/player/FullScreenPlayer.kt:202,209`, `ui/screens/Turntable.kt:328` | "Drag down to leave" gives no sign that anything is happening. The "+30 s" label pops in and out. A single click on the video, or on the record's label, waits about 0.3 s in case it is a double-click. | Move the picture with the drag and fade the label. Act on the first click, and reverse it if a second one follows. | M |
| G19 ✓ | `ui/shell/PlayerBar.kt:381` | The heart does its "just liked" bounce whenever the next song happens to be liked already. | Bounce only when the same song's state changes. | S |
| G20 ✓ | `HistoryStage.kt:1005`, `CollectionPage.kt:746,1178`, `SeeAllStage.kt:741,751` and others | Menu buttons ask Windows for their position on every scrolled frame. Song rows were cured of this on 10 December; these were missed. | Use the same helper, `PlacedBounds`. | S |
| G21 ✓ | Home, Podcasts, Radio, Collection, Browse, See all | Loaded content replaces the loading state in one frame. Only the catalogue page fades between them. | Use the shared swap everywhere. | M |

**Checked and dismissed:** song rows waiting for a double-click before they respond (nothing uses it), and a one-frame flash on returning to a main page (it did not happen).

## H. Third pass: features that do not work, and menus that do something else

This pass covered search, keyboard and mouse input, the mini player, downloads, and every menu item in the app.

### Reproduced with the shipped app's code

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| H1 ✓ | `ui/screens/SearchStage.kt:175-178`, `host/ProviderCommands.kt:168` | **Search suggestions never appear while you type.** The list may only open when the search status is empty, but the app sets it to "Searching…" on every key. It is only cleared once results have replaced the list, so the one time suggestions can show is after a search that found nothing. With that status, suggestions arriving changed 0 pixels; without it, the list opened. It broke on 9 December (`9ced160d`). | Stop tying the list to the status, and give it the shared open and close motion. Also fix Enter: with "beat" typed and the list open it searched for "beatles", the first suggestion. It should search for your words unless you picked a row. | S |
| H2 ✓ | `ui/screens/SearchStage.kt:175`, `:1729` | **A search that finds nothing says nothing.** The page goes back to the one shown before typing, pixel for pixel. The "No results" page exists but cannot be reached this way. | Show the "No results" page once the search has finished. | S |
| H3 ✓ | `ui/shell/PlayerBar.kt:249,324`, `ui/shell/VolumePill.kt:64` | **The volume wheel stops after one step.** Six notches over the speaker changed the volume once. The pill that opens takes over the mouse, so later notches are ignored until it closes about 1.2 s later. The next click anywhere is lost too: the first click on Pause did nothing and the second worked. | When the wheel opens the pill, do not let it take focus. | S |
| H4 ✓ | `ui/screens/DownloadsStage.kt:181` | **The song menu in Downloads closes by itself while anything is downloading.** It vanished one frame after the next progress update, which comes about once per megabyte. | Do not reset the menu when the list updates. | S |
| H5 ✓ | `CollectionPage`, `DownloadsStage`, `ThisPcStage`, `SeeAllStage`, `HistoryStage`, `ChartsStage`, `BrowseStage`, `LibraryStage` | **Right-clicking a song does nothing on most pages.** It works on Home, search results, an artist's top songs, the player bar and the mini player. Tested on Downloads; read from the code for the others. | Use the shared song menu on every song row. This fits with B2. | M |
| H6 ✓ | `MiniPlayer.kt:185` | **The small mini player's menu shows about three items at a time,** because a menu cannot be larger than its window (160 px tall). | Open it in its own small window, as the tray menu does. | M |
| H7 ✓ | `ui/screens/DownloadsStage.kt:1097-1165` | **In a narrow window (under 1100 dp) Downloads builds every song at once.** With 400 songs the first frame took 973 ms, against 141 ms in a wide window. Each progress update took 86 ms against 31 ms. These are off-screen times, so compare them with each other only. | Make each song its own list item, as the wide layout does. | M |

### Clear from the code, not run

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| H8 ✓ | `ui/screens/CollectionPage.kt:516` | **"Add to playlist" on album and playlist pages does not add to a playlist.** It switches "saved on this PC" on or off, so choosing it for a saved song removes that song from your saved songs. | Open the playlist chooser. | S |
| H9 ✓ | `ui/screens/DownloadsStage.kt:533`, `ui/screens/ThisPcStage.kt:535` | **"Add to playlist" never asks which one.** It adds the song to the first playlist in the list. If you have none, nothing happens. | Open the playlist chooser. | S |
| H10 ✓ | `ui/screens/ThisPcStage.kt:554,563` | **Two placeholders look like features.** "Hide from Riff" is forgotten when you leave the page, so the song comes back. "Edit song details" only shows a message with those words. | Save the hidden list and add a way to undo it. Build the editor or remove the item. | M |
| H11 ✓ | `ui/screens/FullPlayerRedesign.kt:1128`, `ui/screens/CollectionPage.kt:532,579` | With no phone connected, "Continue on phone" closes the menu and does nothing. "Send to phone" on an album page only opens the Wi-Fi sync page. | Say that no phone is connected and offer to connect one. Send the song when one is. | S |
| H12 ✓ | `ui/screens/BrowseStage.kt:409,969` | The three-dot button on Browse songs adds the song to the queue at once instead of opening a menu. | Open the shared song menu. | S |
| H13 ✓ | `ui/screens/DownloadsStage.kt:525-532`, `ui/screens/ThisPcStage.kt:527-534` | "Play next" and "Add to queue" run the same command. | Keep one, as the shared song menu does. | S |
| H14 ✓ | `ui/screens/SearchStage.kt:219,241` | In the search box, Escape is always swallowed, so it never goes back even when the box is empty. The wheel over the box moves the page in small jumps, about a third of the normal distance and without the glide. | Let Escape through when there is nothing to close. Use the shared smooth scroll. | S |
| H15 ✓ | `ui/screens/DownloadsStage.kt:284,2191`, `ui/screens/ThisPcStage.kt:175` | Choosing a folder opens Java's own folder window, not the Windows one. Downloads also asks the drive for its free space while drawing, so a sleeping or network drive can freeze the page. | Use the Windows folder picker, and read the drive in the background. | M |

## J. Fourth pass: missing songs, wrong facts and constant background work

This pass followed what runs every second while music plays or is paused, then checked Encore, History, This PC, Radio, Podcasts, Charts, Wi-Fi sync and the Settings sliders. (There is no section I, because I1 is easily misread.)

### Reproduced or measured with the shipped app's code

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| J1 ✓ | `ui/kit/RedesignMediaBlocks.kt:60`; `CollectionPage`, `DownloadsStage`, `ThisPcStage`, `LibraryStage`, `HomeStage`, `SearchStage` | **The "now playing" bars keep dancing while the music is paused.** They follow the current song, not whether it is playing. With that song on the Downloads page, the page asked for 60 of 60 frames; without it, 0 of 60. So the app keeps redrawing for as long as such a page is open. From the code, they also carry on under the full player, and nothing tells them to stop when the window is minimised. | Show still bars when paused, covered or minimised. Move them while drawing instead of rebuilding them (part of D9). | S |
| J2 ✓ | `DesktopLibraryController.kt:302-312`, `desktop-data/.../Repositories.kt:305` | **Every second of music re-reads all kept history.** Five queries run to fill two numbers, and one builds a top-100 list the app never shows. It took 27 ms with 5,000 plays, 194 ms with 25,000 and 1.6 s with 100,000. In the largest case it never catches up, and a one-song lookup waited 0.9 s behind it. It hurts most if you keep history for a long time or imported it. | Read only the two totals, when a page that shows them opens. | S |
| J3 ✓ | `ui/screens/EncoreRedesign.kt:1037-1046,1170` | **Encore calls any day you click "your biggest day".** Clicking Tuesday (9 min) said "Tuesday was your biggest day" although Monday had 23 min. The hour clock does the same with "Your hour is…". Both choices also jump back by themselves while music plays, because new listening resets them. | Say "biggest" only for the biggest. Keep the choice when the numbers update. | S |
| J4 ✓ | `ui/screens/EncoreRedesign.kt:1879-1880,1907` | **"You used to love these, not once lately" can show what you play most right now.** With nothing from a year ago to show, it falls back to this period's top albums. In the test it showed the album played that week. | Hide the shelf when it has nothing true to show. | S |
| J5 ✓ | `DesktopLibraryController.kt` `flushListening`, `history_span` table | **History is stored as one row per second of music.** A made-up history of 1,000,000 seconds (about 3 hours a day for 90 days) made a 271 MB file. | Save up to 5 seconds per row, which the format already allows, or extend the last row. Check first that phone sync and Encore read longer rows correctly. | M |

### Clear from the code, not run

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| J6 ✓ | `DesktopLibraryController.kt:33`, `ui/screens/ThisPcStage.kt:127`, `ui/screens/LibraryStage.kt:148` | **Only the first 500 local songs, by title, can be seen in This PC and Library.** Albums, artists and the song count come from the same 500, and so do "Sounds like this" and the sleep queue. Search still finds the rest. The redesign on 8 December (`213e5fa8`) removed the table that could page through everything. Both pages still receive the full source (`pages`) and ignore it. | Read the lists and counts from `pages`. | L |
| J7 ✓ | `DesktopHost.kt:103`, `ui/screens/HistoryStage.kt:401` | **"Show older plays" stops working at 500 plays.** The button stays but adds nothing. "Search your history" also only looks through the plays already loaded, which is 200 at first. | Load the next page after the last one, and search in the database. | M |
| J8 ✓ | `ui/screens/LibraryStage.kt:347` | Library's Encore card says "this week" but shows the total for all time. | Use this week's total, or drop the words. Do it with J2. | S |
| J9 ✓ | `LibraryScanner.kt:88-90` | When one file in a music folder changes, Riff checks every file in that folder again. The project's own notes put that at 2 s of processor time for 421 files. Copying an album in can set it off several times. | Check only the changed files. Keep the full check for start-up and for when Windows reports missed changes. | M |

**Checked and dismissed:** saving after each command (unchanged data is skipped), pages rebuilding on each second of history (they are shielded), Ctrl+Shift+M losing your volume (it is remembered), the backdrop, record and lyrics while paused, the visualiser in silence, Radio's beacon while its page is hidden, cover loading, and the Settings sliders. The old video player's Autoplay switch does nothing, but the shipped app cannot reach that screen (E1).

## K. Fifth pass: downloads, long playlists and Undo

This pass covered the queue, playlists, downloads, notices, multi-select and background timers. The tests ran the shipped app's own controller and download code on made-up data, with no window, no sound and no internet access.

### Reproduced or measured with the shipped app's code

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| K1 ✓ | `DesktopDownloads.kt:63,140-141` | **Every start re-reads every downloaded song in full.** With 100 songs of 5 MB it read 500 MB and took 2.3 to 3.7 s, and it did so again on the next start. Waiting downloads do not begin until it finishes. The time grows with the number of songs. Songs without saved lyrics are read a second time (`DownloadedLyricsWork.kt:38`); a test with one extra read per song came to 1,000 MB. | At start, compare only size and date. The full check already runs before a downloaded song plays. | M |
| K2 ✓ | `DesktopDownloads.kt:253` | **Quitting while a song downloads stops that song for good.** After a restart it was "Paused" in one test and "Failed" in another, while the songs waiting behind it carried on. | Put it back in the waiting list when the app closes. | S |
| K3 ✓ | `ui/UndoNotices.kt:78-82` | **Undo can take back the wrong thing.** Remove a song from a playlist, then one from the queue within about 5 seconds. The notice says "Removed from queue", but Undo put the *playlist* song back and left the queue as it was. From the code, a removed download or a DJ reorder can get in the way in the same manner. | Tie each Undo to the notice it came with. | S |
| K4 ✓ | `DesktopLibraryController.kt:274`, `ui/screens/CollectionStage.kt` | **Playlists stop at 500 songs.** A playlist of 700 said "700 songs", held 500, and Play queued 500. From the code, local albums and artists stop there too. The command that plays a whole playlist still exists, but nothing on screen sends it. | Load the rest while scrolling, and make Play use the whole playlist. Do it with J6. | M |
| K5 ✓ | `host/LibraryCommands.kt:51` | **Download skips songs from your YouTube Music account when you select several.** Two selected songs gave "0 download requests added; 2 already present, repeated or not downloadable". The rule used by a song's own menu allows the same song. | Use the same rule in both places. | S |
| K6 ✓ | `host/HostContext.kt:1501-1513` | **Every queue change saves every song without a cover again.** Adding one song to a queue of 500 such songs caused 501 saves and about 1.2 s of background work. Local files without artwork are the usual case. | Remember that a song has no cover, and skip saves that change nothing. | S |
| K7 ✓ | `desktop-data/.../DownloadRepository.kt:12` | **You cannot have more than 1,000 downloads,** counting finished ones. Song 1,001 is refused with "Download queue limit reached", which does not explain it. | Count only waiting songs, or raise the limit and say what it is. `DownloadLocations.kt` has its own limit of 2,000. | S |
| K8 ✓ | `host/LibraryCommands.kt:44-57`, `DownloadLocations.kt:35-43` | **Downloading a large selection holds up the app's controls.** Adding 400 songs took 3.2 s, and each one costs a little more than the last. From the code, this runs on the thread that also handles play, pause and skip. | Add the whole selection in one save, away from that thread. | M |
| K9 ✓ | `automix/DesktopAutomixAnalysis.kt:43` | **"Get downloads ready while idle" handles only the first few songs.** Of 60 finished songs offered at once, it took 9 and silently dropped 51. It matters only with smart blending or silence skipping on. | Keep a waiting list instead of dropping songs. | S |
| K10 ✓ | `host/HostContext.kt:562` | At start, each finished download lists the whole audio cache again. One listing took 313 ms with 200 cached songs, so 100 downloads mean 100 listings. | List it once for all of them. | S |

### Clear from the code, not run

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| K11 ✓ | `LibraryTools.kt` | **You cannot change the order of songs in a playlist on this PC.** The commands to move and sort songs still exist, but their only buttons are in a screen the app no longer shows. The Sort menu on the playlist page changes only the view. | Add drag to reorder, or decide it is not wanted (see E2). | M |
| K12 ✓ | `host/LibraryCommands.kt:22-27,176-183` | **Undo notices leave too early.** The notice is meant to stay 6 s and wait while the pointer is on it. A removed download's notice goes after 4 s and a playlist edit's after 5 s, wherever the pointer is. The 4 s timer also clears any newer notice. | Let the notice decide when the offer ends. | S |
| K13 ✓ | `host/LibraryCommands.kt:96-99` | Adding one song to a playlist shows no confirmation. Adding several does. | Show "Added to" and the playlist's name. | S |

**Checked and dismissed:** the rules for queue order, shuffle, repeat, Previous and the radio that fills the queue; the four-times-a-second update to Windows' media controls (it sends only changes); rebuilding the downloads list after each downloaded MB (30 ms with 1,000 songs); and the long-lived lists I followed, which are capped or cleared.

## L. Sixth pass: backups, Home, hidden songs, the sleep timer and covers

This pass covered lyrics, the sleep timer, settings, backups, the sound engine, Home, accounts, covers and window placement. The tests ran the shipped app's own code on made-up data, with Wi-Fi sync switched off, no window, no sound and no internet access.

### Reproduced or measured with the shipped app's code

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| L1 ✓ | `desktop-data/.../DesktopBackupExporter.kt:99,109-112`, `ui/screens/DataTransferStage.kt:16` | **A backup leaves out every playlist and saved song made on this PC.** With two playlists and two saved songs, the file held none of them, and restoring it on a second, empty library brought back no playlists. This limit was written down in November (`docs/desktop/backup-export-status.md`), but the page says it exports "playlists", and the final message says only audio files and sign-in are left out. The one clue is a grey line, "Desktop playlist entries: 5 — not exported". | Export them. If the phone's format cannot hold them, say so before the export starts. | M |
| L2 ✓ | `host/HomeFeedController.kt:19,31,104` | **Home drops the rows you had scrolled to.** With 8 rows loaded, showing Home again after 11 minutes left 3. Returning to the window after 31 minutes does the same. From the code, anyone further down the page is moved up while the rows load again. | Keep the later rows until their replacements arrive. | M |
| L3 ✓ | `catalog/RadioQueuePolicy.kt:20-25` | **A song you hid can come back through the radio.** "Not interested" says "Riff won't suggest this", but the next radio round added that same song to the queue. Only Home, the speed dial and its pins check the hidden list. | Leave hidden songs out of radio rounds, as "Never play" songs already are. | S |
| L4 ✓ | `host/RadioContinuation.kt`, `DesktopDualDeckMixer.kt:1112` | **The "Queue end" sleep timer keeps moving while a radio plays.** Starting from one song, the end moved to song 26, then 56, and stopped at 80, which is over four hours of music. | Stop adding songs while "Queue end" is set. | S |
| L5 ✓ | `ArtworkRepository.kt:237-238` | **Small covers are shrunk roughly.** Riff keeps every fourth or ninth pixel and drops the rest, so thin lines and small text break up. On a made-up 1200 px cover shown at 128 px, the average error was 15.7 of 255, against 6.1 for a normal shrink. | Shrink in halves, or average the pixels. | S |
| L6 ✓ | `ArtworkRepository.kt:276-300` | **A new WebP cover takes about 3.6 times as long to save as a JPEG** (141 to 198 ms against 39 to 54 ms). About 60 ms of that is reading the picture one pixel at a time; reading it in one go took 7 to 9 ms and gave the same result. | Read all pixels at once. | S |
| L7 ✓ | `ui/screens/FullPlayer.kt:157-159` | The time left is rounded down, so a 15-minute timer says "14 min" at once and the last minute says "0 min". If the time runs out while paused, it still says "0 min". From the code, it stays that way until you press play. | Round up, and clear a timer that has run out. | S |

### Clear from the code, not run

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| L8 ✓ | `Main.kt:227-241` | **Closing Riff while maximised forgets its normal size.** The maximised size is saved as the normal one, so after a restart the un-maximised window still fills the screen. Going to the mini player from a maximised window does the same. I checked this in the window library inside the shipped app, not in a real window. | Save the size only while the window is not maximised. | S |
| L9 ✓ | `Main.kt:225-259` | **The window's place is saved only when you close Riff yourself.** After a crash or a Windows shutdown it is lost. The older side panel widths and "always on top" are then put back over the newer ones in the settings file. | Save shortly after each change, and keep those three in one file. | S |
| L10 ✓ | `DesktopWindowStateManager.kt:116` | On the very first start, the window opens in the top-left corner of the screen. | Centre it. | S |
| L11 ✓ | `host/AccountWriteController.kt:123-152` | Opening "Add to playlist" for your YouTube Music account downloads every editable playlist in full, four at a time, to mark the ones that already have the song. The result is kept for 15 minutes. | Check only the playlists on screen, or keep the result longer. | M |
| L12 ✓ | `LibraryTools.kt:199-202` | "min left" in the sleep timer panel is worked out when the panel opens and does not count down. | Refresh it once a minute while the panel is open. | S |
| L13 ✓ | `host/ShellCommands.kt:272,293` | "Start calm sleep queue" and "Sounds like this" choose only from downloads and the first 500 local songs. | Search the whole library. Do it with J6. | S |

**Checked and dismissed:** all 28 on/off settings survive a restart; settings are written safely; lyrics loading and source choice; the "By songs" sleep timer; scrobbling retries; saved accounts; the local video server; crash records; the tray's sleep timer entry; and temporary picture files, which made no clear difference to speed.

## M. Seventh pass: streaming, phone sync, playlist import and sound effects

This pass covered streaming and its cache, live radio, phone sync, playlist import, lyrics search, the equaliser and the sound effects. The tests ran the shipped app's own code on made-up data. The streaming tests used a pretend server on this PC only. The sync tests ran in memory, with Wi-Fi sync never started. Nothing was opened on screen or played aloud.

### Reproduced or measured with the shipped app's code

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| M1 ✓ | `PersistentAudioBlocks.kt:44,102-106` | **A song you start yourself begins later as the audio cache grows.** Before a song opens, Riff counts the size of the whole cache again if the last count is over 30 s old, which it usually is. A song that follows in the queue can be opened early, which hides the wait. This took about 0.2 s with 200 songs kept and 0.8 to 1.0 s with 1,000. Otherwise opening took under 10 ms. The cache has no size limit, only an age limit of 30 days. If playback needs a saved piece at that moment, it waits too (833 ms). | Keep the running total in a small file, and count again only in the background. | M |
| M2 ✓ | `CachedByteSource.kt:509,516-518` | **After a longer connection drop, Riff stops loading ahead for the rest of the song.** After a 6 s drop the whole song still loaded. After a 33 s drop nothing more loaded, even once the connection was back. Playback then has to fetch each piece as it reaches it, with only 1 s of sound in hand, so a slow connection can make it stutter. | Try again when the connection returns. | S |
| M3 ✓ | `CachedByteSource.kt:495` | **If the song's address stops working, for example after a change of network or VPN, loading ahead waits for playback to run into the gap.** With a new address that took 2.5 s to look up, playback waited 2.7 s with 1 s of sound in hand. | Let the background loader ask for the new address itself. | S |
| M4 ✓ | `ui/screens/ImportStage.kt:53-61`, `host/PlaylistImportController.kt:58` | **Picking a match during a playlist import throws you back to the top.** I scrolled to row 296 of 300 and picked a song. The list was replaced by "Working… 300", then came back at row 1. This happens for every pick. | Do not hide the list for a pick, and keep its scroll position. | S |
| M5 ✓ | `host/PlaylistImportController.kt:78-98`, `ui/screens/ImportStage.kt:53` | **Matching a playlist cannot be cancelled on the page, and nothing is kept until every song is done.** Closing Riff with 9 of 14 songs matched left 0 after a restart. Songs are looked up one at a time with a pause between them, so 500 songs take at least 3 minutes. | Save as it goes, carry on from there, and show Cancel. | M |
| M6 ✓ | `sync/DesktopWifiSyncController.kt:340,346,626` | **Turning a phone's sync off does nothing until the phone disconnects.** With sync off, a change from the phone was still saved here. Turning it back on has the same delay: the phone's change was refused, and "Sync now" did nothing and gave no message. | Check the switch for every change, or reconnect when it changes. | S |
| M7 ✓ | `FloatDesktopDsp.kt:58-69` | **Turning off Night mode or Vocal clarity makes a click.** On a steady tone, the sound jumped by 32% of its height for Night mode Strong and 12% for Vocal clarity +9 dB. The code meant to fade Vocal clarity out never runs. This is measured, not listened to. | Fade each effect out over about 30 ms. | S |
| M8 ✓ | `catalog/PlaylistImport.kt:249` | **Songs that appear twice in search must be picked by hand.** If the same song by the same artist comes back twice, such as the single and the album version, Riff picks neither. "2017 Remaster" and "2017 Remastered" also count as different versions. How often this happens with real searches was not measured. | Take the first when the best answers are the same song, and treat those words as one. | S |
| M9 ✓ | `catalog/PlaylistImport.kt:175` | **Accents break in files Excel saves as plain "CSV".** "Déjà Vu" and "Beyoncé" lost every accented letter. | If the text is not valid UTF-8, read it as the Windows format. | S |
| M10 ✓ | `CachedByteSource.kt:487-490` | A song that is already saved is prepared one piece per second and written to disk a second time. A 3.5 MB song took 12.3 s, with no internet use. From the code, the loaded part of the seek bar creeps along meanwhile, and whole-song analysis has to wait. | Go straight to the next piece, and read from the saved copy. | S |

### Clear from the code, not run

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| M11 ✓ | `desktop-data/.../SyncDataBridge.kt:108-113` | **Playlists made on this PC are not sent to your phone.** The sync page says "Saves, playlists and pins" stay in step both ways, but Riff skips everything stored under this PC, as the backup does (L1). | Decide with L1. | M |
| M12 ✓ | `ui/screens/WifiSyncRedesign.kt:397-463` | **The five switches under "What stays in step" are one switch.** They show with two or more phones, or while sync is off. Turning off "Listening history" also turns off liked songs and the rest. | Show one switch for the phone, or make them separate. | S |
| M13 ✓ | `ui/screens/WifiSyncRedesign.kt:441-453` | **"Downloads list" is shown as kept in step, but nothing in the sync code sends it.** | Remove the row, or add the feature. | S |
| M14 ✓ | `host/HostContext.kt:921-931,1003-1013` | **3D sound for headphones does not notice when you plug them in or out.** Riff checks only when you open the device list or change the output in Riff. Until then it can stay off on headphones or stay on for speakers. | Check again whenever Windows changes the output. | S |

**Checked and dismissed:** a full cache (songs are removed about one at a time, as intended); moving a song to the phone when it cannot be played there (Riff says so); the equaliser's maths and headphone profiles; lyrics search while music plays; following Windows' output after a Bluetooth drop; keeping live radio within its limits; phone queue edits; and the sync check that runs once a minute while a phone is connected (about 0.2 s in the background with 20,000 plays).

## N. Eighth pass: skipping in a song, local music, lyrics files and exports

This pass covered skipping inside a song, music folders, lyrics timing and lyrics files, play counts, statistics, episode video, clips, and Windows' media controls. The tests ran the shipped app's own code on made-up data, without opening a window, playing sound or using the internet. N1 used a pretend sound engine whose skips took a set time. How long real skips take was not measured.

### Reproduced or measured with the shipped app's code

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| N1 ✓ | `host/PlaybackController.kt:249-255`, `host/HostContext.kt` `syncAudioQueue` | **Holding an arrow key to skip reloads the whole queue over and over, and can leave the music stopped.** If a second skip arrives before the first has finished, Riff loads the queue again and reopens the song. Holding the key for a second, with skips that take 150 ms, caused 6 to 8 reloads. In 4 of 5 tests the music was still stopped 5 s or more later, because Riff had forgotten that it should be playing. Two quick presses are enough for one reload. | While a skip is running, remember only the newest position and go there next. Never turn "should be playing" off because of a skip. | M |
| N2 ✓ | `LibraryScanner.kt:65,89,98` | **One folder that Windows will not let Riff read breaks more than itself.** The music folder that holds it cannot be added: the scan stops with an error and adds nothing. If such a folder appears later, Riff stops noticing new songs in *every* music folder until it restarts. | Skip what cannot be read, carry on, and keep each folder's watching separate. | S |
| N3 ✓ | `desktop-data/.../SqliteLibraryRepository.kt:364` | **Local albums do not play in track order.** They follow the order in which the files were added. A 10-track album came out as 3, 5, 8, 9, 7, 6, 2, 4, 10, 1. The track numbers are saved but not used. Disc numbers are not read at all. | Sort by track number, then title. Read disc numbers for albums with more than one. | S |
| N4 ✓ | `SyncedLyricsRepository.kt:46` | **Lyrics files beside a song are read as UTF-8 only.** A file saved as Unicode (UTF-16) was refused as "malformed". One saved in the older Windows format lost every accented letter. | Recognise UTF-16, and fall back to the Windows format, as for M9. | S |
| N5 ✓ | `ui/SongActions.kt:66-77`, `ClipExport.kt:381,398` | **"Save a clip" can give the file the wrong type, and replaces an existing file without asking.** For a download in the Opus format, the file is named `.m4a` but holds Ogg sound, which some players will refuse. | Name it `.ogg` in that case, and use the same Windows save window as the other exports, which asks first. | S |
| N6 ✓ | `DesktopEncoreExport.kt:39-41,58,62`, `ui/screens/EncoreStage.kt:74` | **The Encore CSV breaks accents in Excel, and saving over an older file does nothing.** Excel is not told that the file is UTF-8, so "Beyoncé" is garbled. Choosing an existing file is refused, and the page hides the error. From the code, saving to a FAT32 or exFAT USB stick fails too, and the lyric picture has the same limits but does report them. | Add the UTF-8 mark, replace the file once Windows has asked, and say when saving fails. | S |
| N7 ✓ | `catalog/PlayCounts.kt:60-66`, `catalog/PlayCountEnricher.kt` | **Play counts redraw every song row for each batch that arrives.** With 40 rows, the rows were redone 600 to 840 times where 40 would do. If a lookup is refused once, for example during a short connection problem, that song shows no count until Riff restarts. | Let each row listen for its own count, and only remember "no count" when YouTube really answered. | S |
| N8 ✓ | `video/SegmentedPicture.kt:97`, `video/VideoPicture.kt` | **An episode's video freezes for good if its download breaks once.** The picture stopped after 2 s of a 12 s test, nothing tried again, and the app was not told. From the code, moving within the episode does not bring it back either. Leaving the page and returning does. | Fetch again from the current position when no picture has come for a few seconds. | M |
| N9 ✓ | `LibraryScanner.kt:96-101` | **Watching a large music folder gets much slower with each extra subfolder.** 500 folders took 0.2 s, 2,000 took 1.6 s and 4,000 took 4.5 s. Riff does it twice at start, and again after every change in the folder (2.8 s for 4,000 with nothing new). | Look folders up directly instead of comparing each with all the others. | S |
| N10 ✓ | `ui/lyrics/LyricsTiming.kt:33-42`, `SyncedLyricsRepository.kt` `preferences` | **The lyrics timing slider jumps back after you let go, on Japanese songs.** Every step of the drag reads and saves the lyrics again. That took 63 ms for a Japanese song, 19 ms for Korean and 9 ms for English. After a quick drag, a slider with the Japanese delay jumped back by 1.6 s of timing and needed 1.8 s to catch up. | Apply the new timing at once, and save only when you let go. | S |
| N11 ✓ | `desktop-data/.../EncoreRepository.kt:345-349` | **With a long history, Encore adds up everything you ever played, twice, every 2 s while music plays.** With 25,000 plays over two years, refreshing "this week" took 0.3 s, almost all of it on those two totals. With the normal 90 days of history it took 0.05 s, which is fine. | Use the all-time totals Riff already keeps, and take off what came later. | S |
| N12 ✓ | `desktop-data/.../SqliteLibraryRepository.kt:229`, `DesktopCatalog.kt:12` | **A guest artist splits a local album into several.** Four songs of one album, two of them with a guest named, became 3 albums, and the main one held only 2 songs. A compilation would get one album per artist. The "album artist" tag is not read. | Read the album artist tag, and group by it. Without one, group songs of the same album name in the same folder. | M |

### Clear from the code, not run

| # | Where | What happens | Change | Size |
|---|---|---|---|---|
| N13 ✓ | `host/HostSnapshot.kt:472-473`, `LibraryTools.kt:71-72` | **Riff never shows how a music folder scan is going or what went wrong.** It keeps the progress, the errors and the list of files it could not read, but the only page that showed them cannot be opened any more. | Show them on This PC. | S |
| N14 ✓ | `ui/SongActions.kt:67`, `ClipExport.kt:47-65` | **"Save a clip" always takes the same part:** 0:30 to 1:00, or the first 30 s of a song under 1:30. You cannot choose. The code that finds the chorus is not connected. | Start at the chorus, and let the start and end be moved. | M |
| N15 ✓ | `DesktopOSCoordinator.kt:121` | Windows' own media controls grey out Previous and Next when one song is queued. In Riff, Previous restarts that song, and a radio or autoplay can add more. | Keep Previous on, and follow what Riff's own Next can do. | S |
| N16 ✓ | `DesktopSharedLinks.kt:26-41` | YouTube links of the forms `/live/…`, `/embed/…` and `/@artist` are not recognised. | Add them. | S |
| N17 ✓ | `LyricModels.kt:313-343,361-385` | **Check first.** Lyrics files can carry their own timing correction (`[offset:…]`). Riff adds it, while the usual rule is that a positive number shows the words *earlier*. The phone app does the same, and has a test for it. | Compare with a few real files, then change both apps together or neither. | S |

**Checked and dismissed:** counting plays for Last.fm and ListenBrainz; opening Riff twice; keyboard shortcuts that work outside the app; the tray; keeping the PC awake; noticing a metered connection; M4A export; the visualiser when idle; start times in the queue at other speeds; search history (saved only on Enter); the lyric highlight; and moving covers.

## O. Ninth pass: kept songs that vanish, and pages that lose their rows

Found by reading the code on 23 December. The first nine are fixed in the third batch, each with a test. O10 to O12 turned up while the dead code was removed. O10 is fixed; O11 and O12 are open. None was reproduced in the running app.

| # | Where | Problem | Change |
|---|---|---|---|
| O1 ✓ | `DesktopCacheReduction.kt`, `DesktopLibraryController.kt` | **Every streamed song is removed from the cache three days after it was fetched, even one played daily.** Nothing marks a song as heard, so the daily clean-up takes them all for skipped. Settings promises 30 days. | Mark a song heard after 30 seconds, or half a short song. |
| O2 ✓ | `DesktopCacheReduction.kt` | "Last played" is really the day the song was fetched. | Also use the time its folder was last opened. |
| O3 ✓ | `ui/screens/StorageSettingsCard.kt` | Lyrics always show 0 B and cannot be cleared: the card measures a folder that is never used. | Measure and clear the lyrics in the database. |
| O4 ✓ | `host/LibraryCommands.kt` `loadCollection` | Back to a local album or artist empties the page while it loads, and can lose the place in the list. | Keep the last few in memory. |
| O5 ✓ | `host/ProviderCommands.kt` `browse`, `ui/screens/SeeAllStage.kt` | **Loading further rows on a See all page replaces the list with a loading page**, and an error replaces it for good. | Keep the rows and add under them. |
| O6 ✓ | `host/HomeFeedController.kt` | When Home's next rows cannot be read, the whole page becomes an error page. | Keep the rows shown. |
| O7 ✓ | `host/RadioContinuation.kt` `refresh` | Refreshing the queue offline removes the suggested songs and says nothing. | Put them back and say so. |
| O8 ✓ | `host/QueueCommands.kt` `AddTracksToQueue` | One unavailable song makes the whole album fail to queue. | Add the ones that can play and say how many. |
| O9 ✓ | `host/LibraryCommands.kt` `RemoveAllDownloads` | Removing all downloads saves once per song on the thread that also handles play and pause. | One save for all. |
| O10 ✓ | `ui/SongActions.kt`, `host/ShellCommands.kt` | "Sounds like this" in the song menu can never find a song. Nothing on the desktop records the sound profiles it reads, so it always says "Analyse more songs on this PC". | Taken out of the menu. |
| O11 ✓ | `ui/kit/RiffDragAndDrop.kt` | Some song rows (search and catalogue lists) can be picked up and dragged, but nowhere accepts the drop. Only the old queue list did. | Let the new queue accept it, or stop the rows from being dragged. |
| O12 ✓ | `host/ShellCommands.kt`, `audio/SleepQueue.kt` | "Start calm sleep queue" cannot tell which songs are calm. It ranks by the same sound profiles that nothing records, so it plays the first 25 songs in library order. | Rank by what is known (tempo, loudness), or take the button out. |

## F. Stopping it from coming back

The first batch added 22 tests. They cover part of F6 to F10.

| # | Change | Size |
|---|---|---|
| F1 | Extend `MotionLintTest`: no animated opacity with `ModulateAlpha`, no raw pop-ups outside the shared one, no `if (open)` around a pop-up that is always "expanded". From the second pass: no wheel handler that ignores whether the wheel was already used, no `.focusable()` after `riffClickable`, and no gesture handler that uses a value it was not told to keep current. | S |
| F2 | Pixel tests for the main transitions: page switch, Back, menu close and background change. The off-screen test used for this review shows the approach works without opening a window. | M |
| F3 | Fail the build when the release shrinker removes a whole app class that is not on a short allowed list. | M |
| F4 | Record frame times for a fixed tour (each page twice, player open and close, resize) before and after each step. | M |
| F5 | A test that presses every menu item and checks that the command it sends matches its label. It would have caught H8 to H13. | M |
| F6 | A test with 1,000 local songs that reaches the last one, and a test that an open page asks for no frames while music is paused. They would have caught J6 and J1. | S |
| F7 | Tests for: quitting during a download and starting again, two different removals followed by Undo, a playlist of 700 songs, and how much is read from disk at start. They would have caught K1 to K4. | S |
| F8 | Tests for: a backup restored into an empty library, Home refreshed after scrolling down, a hidden song offered by the radio, and "Queue end" with a radio playing. They would have caught L1 to L4. | S |
| F9 | Tests for: a 40-second connection drop in the middle of a song, opening a song with 1,000 songs in the cache, picking a match far down an import, and turning a phone's sync off while it is connected. They would have caught M1, M2, M4 and M6. | S |
| F10 | Tests for: ten quick skips while each one is slow, a music folder with a subfolder that cannot be read, a local album whose files were added out of order, and an episode video whose download breaks. They would have caught N1, N2, N3 and N8. | S |

---

## Suggested order

1. **Get the build working and measure** (F4). Needs one download and one visible launch.
2. **Quick, visible repairs:** J1 to J4 and J8, which are small and either save constant work or correct wrong facts. Then K2, K3, K5, L3, L4, M4, M6 and N2 to N6, which lose, mix up or ignore what you asked for. Then N1, M2 and M3, which can stop or interrupt the music. Then H1 to H4, H8 and H9, because they are broken features or menu items that change the wrong thing. Next G1 to G9 and G12, then the other small items in H, K, L, M and N. Then A1 to A4, A7, C3, B1, B6, D8, D9, plus the F1 checks.
3. **Shorter timings** (C1, C2, C4), judged by you in the app.
4. **Bring back the missing songs and history** (J6, J7, K4, L1, L2, N12, and K11 if you want it). This comes before the deletions, which would otherwise remove code J6 may need.
5. **Delete dead code** (E1 to E4), in its own commits with no behaviour change. Doing this before the larger work means less to change twice.
6. **Shared menus and sheets** (B2 to B5, with H5, H6 and H10), and the remaining transitions (A5, A6, A8 to A11, and G10 to G21 except G12).
7. **Deeper lag work:** K1 and M1 first, because they slow the start of the app and of the songs you pick. Then N8, K8, L11, H7, H15, J5 and J9, D1 to D3, then D4 to D7, measured at each step.

## Decisions for you

1. **Is Windows work open again?** Answered on 22 December: yes, for the bugs in this list.
2. **May the locked timings change** (C1)?
3. **May the missing Compose Gradle plugin and desktop libraries be downloaded?** Without them the real build, the PR lane and an installer cannot be made here.
4. **May the app be opened once** to record real frame times? You would do the clicking.
5. **Unconnected features and the updater** (E5, E6): delete or keep?
6. **Should backups and phone sync include playlists made on this PC** (L1, M11)? If yes, the phone app may also need a change before it can read them.
