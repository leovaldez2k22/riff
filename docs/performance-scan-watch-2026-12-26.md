# Performance scan of Watch (26 December 2026)

> **Fixed since, on the same day.** What was changed, and the two points that were not, is in [performance-fixes-1.0.md](performance-fixes-1.0.md). The text below is the scan as it was.

A reading of Watch's code at `e3d066b7` for places where it can be made faster, lighter on the battery or smoother. Asked for by the owner as a list only: nothing was changed, no test build was made and no phone was used. It follows the scan of the rest of the app, which the owner has in a document of their own.

"Sure" means the code shows that the work is done. How much time it takes was not measured for any of them, so the order is a judgement. "Measure" marks where a phone has to say whether it is worth it.

All files are in `app/src/plus/java/com/musicglass/personal/watch` unless named otherwise. Line numbers are of `e3d066b7`.

## Do first

| | What happens now | Where | Better | Risk | How sure |
|---|---|---|---|---|---|
| 1 | **While a video plays, everything Watch keeps on the phone is read again every 5 seconds.** The player's service saves the place of the video; that raises one counter for the whole database, and every page and list on the screen reads its part anew. The shell alone reads up to 500 places, and the changed table of places makes the cards compose again, also those hidden under the open video. The count of mobile data does the same every 15 seconds, for a number only its own page shows. | `MusicPlaybackService.kt:522-529` (main), `WatchStore.kt:32,83-91`, `WatchHome.kt:64-65`, `WatchShell.kt:191`, `WatchData.kt:74`, `WatchThings.kt:67-70` | A counter for each kind (places, lists, follows, things), and the playing video's place not told to the cards until it is left | Low; a page that listens to the wrong counter would show something old | Sure |
| 2 | **Tapping a video makes the pages compose again just as it grows out of its card.** Counting the opened video raises the one counter of all settings, so everything that reads any setting is redone, and two effects begin anew. On top of that the shell reads the player's whole state at its top, so each step of starting (resolving, buffering, playing) runs through it again. | `WatchModel.kt:349`, `WatchSettings.kt:330,369`, `WatchShell.kt:129,154,156,158,195` | The count of opened videos without that counter, or after the animation; the player's id and error read through `derivedStateOf` | Low | Sure that it happens; measure how many pictures it costs |
| 3 | **Home and Subscriptions begin empty every time and wait for the network.** What they last showed is not kept. Signed out it is slower: Home waits for all of up to 8 channels and every chosen subject, and Subscriptions for up to 24 channels, so the slowest answer decides. | `WatchModel.kt:587-600`, `WatchSubs.kt:192-196`, `WatchFeed.kt` | Show the last page from the phone at once and put the new one in its place; signed out, show what is there after the first answers | Middle: an old page must not jump under a finger, and belongs to one account only | Sure |
| 4 | **While the keyboard slides in or out, all of Watch is composed again for every picture of it.** Only "is it there" is needed, but its height is read. The search page does the same once more. | `WatchShell.kt:198`, `WatchSearchPage.kt:156` | `derivedStateOf`, so that only the change from no to yes counts | Very low | Sure |
| 5 | **The glow under a playing video takes a copy of the picture 5 times a second on the main thread,** which has to wait for the graphics chip each time, and the page is drawn again 10 times a second. | `WatchGlow.kt:145,157-166` | Copy away from the main thread or less often; draw only when the light really changed | Middle: the glow must stay as smooth as it looks now | Sure where; measure how long the wait is |

## Next

| | What happens now | Where | Better | Risk | How sure |
|---|---|---|---|---|---|
| 6 | While the row of topics fades in under the picture, which is while a finger scrolls, the whole video page is composed again for each step of the fade | `WatchVideoPage.kt:154,181` | Ask only "is it there" in the page, and read the fade where it is drawn | Very low | Sure |
| 7 | Checks that never rest. The tools look 10 times a second, also when no video is there; skipping looks 4 times and the history once a second, also while paused. Nothing stops them when the app leaves the screen | `WatchTools.kt:192`, `WatchSkip.kt:102`, `WatchModel.kt:566-571` | Sleep until something plays; the tools' fast look only while a loop or an undo needs it | Low; skipping has to go on with the screen off | Sure; measure the battery |
| 8 | Search results are filtered from the beginning whenever the list is put together again, and with number 1 that is every 5 seconds while something plays | `WatchSearchPage.kt:195-201` | `remember` them, as Home does | Very low | Sure |
| 9 | In Subscriptions, each picture of a scroll goes through the whole list of videos once for every card in sight | `WatchSubs.kt:109`, `WatchPreview.kt:81`, `WatchModels.kt:192-193` | A table made once per page, as Home has | Very low | Sure |
| 10 | A finger on the time line makes all controls compose again for every move | `WatchStage.kt:210-214`, and `scrub` in the same function | Read the place only in the line and in the little picture | Low | Sure |
| 11 | A card that rests in the middle for a second asks YouTube for two streams: the small one it shows and the full one, in case it is opened | `WatchPreviewPlayer.kt:78,81` | Ask for the second only once the preview has played for some seconds | Low; opening such a video right away is a little slower | Sure; measure the gain |
| 12 | The app's list of what Android should prepare at installation has no line of Watch, so its first opening and first scroll run unprepared | `app/src/main/generated/baselineProfiles/baseline-prof.txt`, `benchmark` | Add Watch's Home, search, a video and Shorts to the recorded walk | Low; needs a phone or emulator run | Sure |

## Larger or smaller things

- **Video drawn as part of the page** (`WatchStage.kt:233`, `WatchShorts.kt:154`): on its page and in Shorts the picture goes through the app's own window, so the window is drawn for every picture of the video. A surface of its own costs less battery, but cannot be rounded, shrunk or seen through the glass. Only worth trying once the page rests, and only if a phone shows a clear gain. This has the highest risk of the list, because the picture could flash at the change.
- **Lists stay in memory** (`WatchModel.kt:188-189`): every search, channel and playlist opened stays until Watch is left. Keep the last 20 to 30.
- **A running download** makes Home sort its downloaded videos anew twice a second (`WatchHome.kt:103-105`, `KeepRun.kt:101`). Read there only whether one was finished.
- **Reading YouTube's answers** happens away from the main thread, so it does not make anything stutter. It does some work twice: the menu of each video is searched two times (`WatchReader.kt:81,133`), and each chat line about ten times (`WatchChat.kt:121-130`).

## Shared with the rest of the app

Watch uses Listen's bottom bar and image memory, so what the first scan found there counts here too: the bar being rebuilt while it shrinks, its hidden second copy, and the memory for pictures. Fixing them once helps both sides.

## Already good

Requests and reading are off the main thread. The page of a video and its stream are asked for at the same time. The next video and the next three Shorts are looked up ahead. The pages under an open video are not drawn. The place in the video is read where it is drawn, in the time lines of the page, the small player and Shorts.

## The blue outline in search (seen on the owner's phone)

It is Watch's mark for keyboards and remotes: a blue outline around whatever the arrow keys stand on. It is not meant to be seen by anyone who uses a finger.

**Cause** (`WatchKeys.kt:84-117`): backspace and enter of the phone's own on-screen keyboard are taken for keys of a real one, so the outline appears. It goes away only when Android reports a change from keys to touch, and typing on the screen never causes one. It also stops following after 0.7 seconds, so it stays where it was, over whatever comes to stand there.

Seen again on the emulator: open search, press backspace in the empty field, and the outline comes; go to another page by finger, and it still lies over that page.

**Fix, not made:** do not count keys of the on-screen keyboard, put the outline away at any touch and at a change of page, and add a test for both. Small and of low risk.

## If this is started

1, 2, 4, 6, 8, 9 and 10 are small changes that belong together, with the blue outline. 3 and 5 are each a piece of their own. 12 comes last, when nothing else changes. Before and after should be measured on a phone, which still waits for the owner's word.
