# Overnight report: 0.46.0, 4–5 December 2026

Plan: [docs/implementation-plan-0.46.0-2026-12-04.md](../docs/implementation-plan-0.46.0-2026-12-04.md). Its section 15 has the log (what each commit did, what was checked and what was not) and 83 numbered decisions. This page is the short version.

Work ran from 01:28 on 4 December to about 10:15 on 5 December, on the local branch `phone-0.46.0` (from 5ab66979, now the commit that adds this report, 41 commits). Nothing was pushed, tagged, merged or signed with the release key. Nothing was written to the YouTube Music account. Riff for Windows was not touched.

## Finished

Every item of the plan is built and committed, and each has its row in the log:

| Item | What |
|---|---|
| 1 | "See all" no longer crashes on a record that YouTube lists twice |
| 2 | The update notice is a small window on Home with Later and Skip this version |
| 3 | Artist page: songs, then the records as a shelf |
| 4 | "See all": a field of covers, or a wall of posters |
| 5 | Podcasts page and the episode player (film seek bar, chapters, 15 / 30 s, speed, places kept) |
| 6 | Radio: the building of lit windows, a room per station with Listen and Watch |
| 7 | Home: greeting, cover colours, moods sheet; the speed dial as it was |
| 8 | Library: the field of covers, or the list |
| 9 | Encore page: the heap, days, the clock, fact cards, top lists, calendar, coins |
| 10 | Search: field at the bottom, the best match as a large cover |
| 11 | Eight widgets |
| 12 | The queue |
| 13 | Notification cover follows the song (fix; the old phone's fault could not be made to happen, see below) |
| 14 | Android 12: glass no longer shows the page before (reproduced on API 31, failing before, passing after) |
| 15 | New player output icons, two-tone |
| Toybox | The year story: 188 of its 212 scenes can be shown; the sample year shows 164 |

Also found and fixed tonight, beyond the plan:

- **Live stations failed at random** ("This station could not be reached") on about half of the cold starts. YouTube hands out its player in two builds, and Riff could solve only one. Ten cold starts of ten now play. **Released 0.45.0 has this fault, and Riff for Windows very probably has it too** (`DesktopProvider.kt`, `LiveHls.kt`): that is not changed or tested.
- Vibration closed Riff on some Android 11 phones (also in 0.45.0). Songs that YouTube marks as podcast episodes are songs again, also in a queue saved by 0.45.0. Tall widget covers.
- Speed on your phone: Radio went from 10–17 % late frames to about 2 %, Encore's fact cards from 46 ms to 14 ms a frame, Toybox from 37–51 fps on some scenes to a steady 60. Opening Radio loads about 2 MB instead of 11.
- Watch (episodes and stations) showed a black box while the picture loaded, up to 17 s on mobile data. The still now stays until the picture moves.

Checks: the full PR lane (`python scripts/quality/verify.py --lane pr`) passes (PASS_LOCAL, every gate) on the third run; the first two runs found real faults, now fixed (see below). Emulator lanes: Riff on API 36, 30 and 31, Riff+ on API 36 and 30. Update from 0.45.0 to 0.46.0 tested on an emulator. Release sizes without the release key: Riff 11.50 MiB (phase 0: 10.4, goal at most +2), Riff+ 129.95 MiB (phase 0: 128.8).

## What to look at on the phone, in order

The phone has **Riff+ Debug** (package `com.musicglass.personal.debug`), signed out, with the **sample year switched on**. It is the build from 05:25 (commit e149604e). The fixes after it change only tests, lint findings and the docs, except one: the calendar's weekday letters now follow a language change while Encore is open. The phone was unplugged before I could install the very last build. It is ready, and this one command installs it while keeping its data:

```powershell
& "C:\Volume D\Riff\.toolchainndroid-sdk\platform-toolsdb.exe" install -r "C:\Volume D\Riffppuild\outputspk\plus\debugpp-plus-debug.apk"
```
 The real Riff is untouched. The launcher icon **"Riff sample year"** switches the sample year off and on; it exists only in the debug build.

1. **Home**: the greeting and the colour that follows the cover in front; the moods button top left; the Toybox card under the speed dial.
2. **Toybox**: tap the card. Play with a few scenes; Share at the end.
3. **Encore** (Library, then Encore, or the Toybox card's page): the heap (drag, throw), then scroll: days, the clock, the fact cards, top lists, the calendar, coins.
4. **Radio** tab: the building; tap a window to step into the room; Listen, then Watch. Keep the volume low.
5. **Podcasts** tab: the stage, then Listen on an episode; Watch, chapters, 15 / 30.
6. **Search** (round button bottom right): type an artist; open the large cover.
7. **Artist page** from Search: songs, then the record shelf; "See all" for the field and the posters.
8. **Library**: the field of covers; the switch to the list.
9. **The queue** from the player: hold a song to move it, swipe to remove it.
10. **Widgets**: long-press the home screen, Widgets, "Riff+ Debug". Nothing was placed on your home screen.
11. **Sign in** in the debug app if you want to see your own feed, library and history; that was not checked.

## Partly done or not started

- Everything signed in: Home with your feed, Library with your lists, Search, artist pages with follows, signed-in Radio sound alone, likes from widgets.
- Item 13 on the phone where it happened: the fault could not be made to happen here, so the fix is not proven.
- Not seen on the phone: widgets on the launcher, the lock screen, tilt on Encore, full-screen Watch, Android Auto, Cast, a slow phone for Toybox (goal 30 fps).
- Leftovers from the plan's own list: the Download row in an episode's "…" sheet while signed out; the Library sign-in button over the pile at 200 % text on 360 × 640.
- Riff for Windows: none of 0.46.0, and the station fault above.

## Decisions I made for you that you may want to change

All 83 are in the plan, each with its reason. The ones most likely to matter to you:

- 24 of Toybox's 212 scenes are never shown: they need things Riff does not keep (tempo, shuffle, sleep timer, commutes). (7)
- No Toybox under 5 hours and 30 songs: the ordinary year story stays. (8)
- Toybox's card stands under the speed dial on Home; nothing above it moves. (12)
- Toybox draws with fewer shadow samples, and steps down further (as far as 62 % of the pixels) as soon as frames come late. Slightly more grain in soft shadows. (80)
- Encore's heap shows at most 14 covers or 13 artists. "Every day" shows at most twelve months. (62, 67)
- Riff's Home puts YouTube's mixes first; Riff+ keeps Encore's own mixes there. (45)
- Mood photographs (Openverse, Wikimedia) are gone from the phone app; Riff for Windows keeps them. (51)
- Stations play 30 s behind the live edge, and sound-only falls back to the cheapest picture stream, unseen. (52, 53)
- A song that YouTube calls an "episode" but that names an artist and no show is treated as a song. (79)
- No follow button on the artist page: it would write to your account. (19)
- The "See all" button is hidden where YouTube's link starts with "UC" (it came back empty signed out). (18)

## Checks that failed or were not done

- The full PR lane failed twice before it passed. The first run found 13 lint errors, 6 failing unit tests and 3 device tests not placed in a lane; all fixed. The second run found the slow first test described below.
- The Riff+ emulator lane on API 36 had one failure (the slide-up of the mini player, 3,366 pixels off at the very start). Run alone on a fresh emulator it passed four times of four. The whole lane was not run again.
- `StaleGlassDeviceTest` fails on Android 11 by design (the glass is solid there): it is now placed in the lane for API 31 and up only.
- In Riff+ the first unit test of a fresh test process takes about 27 s just to draw its first frame. Once, with both editions' tests running at the same time, it went past 120 s. The radio page's first wait is now 120 s. The cause in Riff+ was not found.
- Not run: the full emulator lane on API 31; any test on a real Android 11 or 12 phone; signed-in tests; NVDA and Windows (none of 0.46.0 is there).
- Toybox on a weak phone: there is none here.

## Things you should know

- **I muted your phone while you were using it.** Between 07:38 and 07:39 someone raised the phone's media volume five times. My volume guard put it back to 0 each time. I was not using the phone then, so that was very likely you. The guard is stopped now. Sorry.

- **Mobile data**: your phone was on mobile data most of the night. Android counts **625 MB** of mobile data for the debug app (streams for station and episode checks, cold starts, page measurements). Wi-Fi came back around 06:50.
- **Audio focus**: starting music in the debug app took the audio focus from the real Riff, which had been paused since about 01:45. Nothing in the real Riff was touched; it was still 0.45.0, last updated 1 December, when I last looked (05:20).
- **Volume**: a guard kept the media volume at 0 all night. It is stopped. Your media volume is still at 0 (it was 4 on Bluetooth and 7 on the speaker before), because the phone was unplugged before I could put it back.
- **Stay awake while charging** was turned on for the night (Developer options). The phone was unplugged before I could turn it off again: please switch it off under Settings, Developer options, Stay awake, or run `adb shell settings put global stay_on_while_plugged_in 0`. It was off before.
- A "Riff Preview" helper app for measuring was refused by the safety check of this session, so measurements used the debug app alone. No helper app was installed.
- The Windows app, the other worktrees (`Riff-0.45.0`, `Riff-linux`) and your uncommitted files were left alone. My temporary worktree `Riff-upgrade-test` is removed.

## What I need from you

1. Look at the phone in the order above, and tell me what to change.
2. Sign in on the debug app, or tell me to check the signed-in pages another way.
3. Decide whether to fix the station fault in Riff for Windows, and whether 0.45.0 needs a quick fix release for it and for the Android 11 vibration crash.
4. When you are happy: the release itself (signing, push, tag, GitHub), which only you do.
