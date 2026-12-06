# Owner's review of 0.46.0, 5 December 2026

The owner's changes after looking at the overnight build (`phone-0.46.0`, report in `reports/overnight-0.46.0-report.md`). **Written down only: nothing here is to be built until the owner says so.** Each entry keeps the owner's words; "Note" is what the build already knows about it, for planning later.

## 1. Riff Wrapped (Toybox, the year story)

| # | Kind | Change | Note |
|---|---|---|---|
| 1.1 | Bug | Data binding: replace placeholder stats with real user data by ensuring the data fetch resolves before rendering the Wrapped view. | The phone's debug app has the **sample year switched on** (debug build only, launcher icon "Riff sample year"); its numbers are invented on purpose. Check first whether that is what was seen, then whether real history ever shows placeholders. |
| 1.2 | UX/Copy | Tone adjustment: rewrite the "Come and play with it" text (Home and Encore card) to a more professional and engaging tone. | |
| 1.3 | Bug | Gesture mapping: fix tap-to-advance on all story cards so it consistently goes to the next page. | |
| 1.4 | Feature | Tap and hold pauses the story, as in Instagram Stories. | |
| 1.5 | Bug | Share: take the screenshot only once the current screen has fully loaded all its assets. | Today the picture is taken when the page says it has put its buttons away and drawn. |
| 1.6 | Feature | Instead of default background music, play a segment of the user's top YouTube track from their Wrapped data during the story. | Toybox's own sound is made in the page today. Streaming needs the network (the story loads nothing from outside the app today) and audio focus. |
| 1.7 | Lifecycle | ~~Hide the Wrapped entry point after 7 January.~~ **Dropped (owner, 5 Dec): keep 31 January.** | The season stays 1 December to 31 January, as built. |

## 2. Home

| # | Kind | Change | Note |
|---|---|---|---|
| 2.1 | Bug | Background: back to the original default (dark glow); custom backgrounds only from explicit settings or album art extraction. | 0.46.0 Home takes its colour from the cover in front of the shelf. |
| 2.2 | UI | Global typography: scale base font sizes down about 10–15 %. | Check against large text sizes and the accessibility sweeps. |
| 2.3 | UI | Hierarchy: artist name and play count in secondary grey, so the playlist, album and song titles stand out. | |
| 2.4 | Bug | Restore the "Home" title at the top. **Owner, 5 Dec: keep the greeting and the moods button; move them down to make room for the title.** | 0.46.0 shows the greeting there instead (decision 44). |

## 3. Podcasts

| # | Kind | Change | Note |
|---|---|---|---|
| 3.1 | Feature | Video player: replace the single-tap full-screen exit with a YouTube-style player: timeline, playback controls, settings. | |
| 3.2 | UI/Animation | Listen/Watch pill can be dragged: it pops out, morphs with the liquid glass shader, and snaps back to its shape, size and colour on release. | |
| 3.3 | UI/Animation | Shared-element transition between the mini player and the full episode player, as in the music player. | |
| 3.4 | UX | Volume and output (listening device) out of the "…" menu, onto the player itself. | |

## 4. Radio

| # | Kind | Change | Note |
|---|---|---|---|
| 4.1 | UX | Volume and output on the player itself, as in 3.4. | |
| 4.2 | Feature | The same YouTube-style full-screen video player as 3.1. | |
| 4.3 | Feature | Go Live: a "Live" button shown only when the stream is behind (paused, buffering); a tap jumps to the live edge. | Stations play 30 s behind the live edge on purpose (decision 53); "behind" has to mean more than that. **Owner, 5 Dec: agreed.** |
| 4.4 | UI/Animation | The drifting picture in Listen mode 75 % slower. | `DRIFT_SPEED` in `RadioRoom.kt` (0.17 today). |
| 4.5 | UI/Animation | The draggable liquid glass Listen/Watch pill of 3.2. | |

## 5. Search

| # | Kind | Change | Note |
|---|---|---|---|
| 5.1 | Bug | Tapping an artist's name opens that artist's page. | |
| 5.2 | UI | Less height and padding for the search field and the category tags above it. | |
| 5.3 | Bug | Background back to the default, as 2.1. | |
| 5.4 | UX | A category tag scrolls down to that row on the same page instead of opening "See all", like the Radio building. | |
| 5.5 | UI | Smaller artist cards in Recent searches. | |

## 6. Artist page

| # | Kind | Change | Note |
|---|---|---|---|
| 6.1 | UI | Smooth the colour bars of the top songs (anti-aliasing or a gradient), no pixels. | |
| 6.2 | Feature | A video's thumbnail plays the video, not the sound alone. | |
| 6.3 | UI/Animation | On scroll, the large artist name crossfades into a small sticky title, on a gradient that merges into the page. | |
| 6.4 | UI/UX | Crop the artist picture by its focal point or faces, so group photos (One Direction) keep everyone. | |

## 7. Everywhere

| # | Kind | Change | Note |
|---|---|---|---|
| 7.1 | Feature | Album and playlist pages, full layout: each song shows its length and total plays. | The owner's own request: the earlier rule kept those pages unchanged (memory, 3–4 December). Only these two values are asked for. |

## Designs agreed

### Full-screen video player (3.1, 4.2; with 3.4, 4.1 and 4.3), final on 5 December

Canvas: https://claude.ai/artifact/HSP5huBBEz9uj4ibN9DbCJ (six landscape screens, 873 x 393). The owner: "looks good, lets finalize the design for the player". Not built yet.

- A tap on the picture shows the controls; they hide after 3 s of playing.
- Top: back to the episode player (or the room), title and show, the output pill and a volume slider on the player itself, settings.
- Middle: back 15 s, play / pause (white circle), forward 30 s.
- Bottom: time and length, the current chapter (a tap opens the chapters), speed, chapters, lock, leave full screen.
- Timeline in Riff pink: played solid, loaded medium, the rest faint; chapters as gaps.
- Holding the timeline: thicker bar, the episode's film frame and the time above the finger, the chapter name at the top, a haptic tick at each chapter.
- Settings, a panel from the right: quality (Auto to 144p; at most 480p on mobile data), speed, captions, sleep timer, sound only (keeps the place).
- Double tap the left / right third: back 15 s / forward 30 s; each further quick tap adds the same step, shown as a growing total from that edge, a tick per step. The middle third only shows the controls (a single tap waits about 0.25 s). Off while locked and with TalkBack.
- Drag down: back to the episode player. Pinch: fill or fit.
- Lock: touches are ignored until the lock is held. With the controls hidden only a 3 px progress line stays.
- Radio: a LIVE mark (deep pink, for contrast), the timeline only as far back as the station keeps, forward stops at live; "−4:12 behind live" and a white Go live button with a pink dot when more than 30 s behind.

## 8. Riff Wrapped, second look (6 December)

The owner, after using the build: "wrapped didnt turn out as i thought". Causes were found by running every scene headless at 393 x 873 and 360 x 640 (`scripts/toybox/check_scenes.py --shots`) and by reading the code. Not built yet.

| # | Owner | Cause found | Proposed fix |
|---|---|---|---|
| 8.1 | "some texts overlap at the top" | The small sentence above each title (`.top` in `assets/toybox/style.css`) sits a fixed 62 px below the top, right under the year and Sound row, while the 3D title is placed by its own height. A two-line sentence, a long title, or a short screen (360 x 640: "Sunday / is when you live", "Strum it") runs them into each other. | Lay out the top as one column, measured each scene: controls row, then the lead-in line, then the title, with a fixed gap. The title shrinks to fit the space left, never the other way round. The checker fails any scene where two of them touch, on all four sizes. |
| 8.2 | "different music for each but its a whiplash when one song changes to the next ... whats your solution" | `ToyboxAudio.kt` changes song on every change of scene kind: it stops one clip dead, waits for the next stream to resolve (a gap, in which Toybox's own synth briefly comes back), then starts the next song at a quarter of its length, often mid-phrase. | (a) Fewer changes: a song holds for a chapter of three or four scenes, and changes only when a scene is about a song, which then plays that song. (b) A 2 s crossfade with two players overlapping, never a stop. (c) The next song is resolved and buffered during the scene before, so there is no gap and the synth never cuts in. (d) Each clip starts at its loudest part, from the Automix analysis when Riff has it, else at 35% of the song, faded in. (e) Hold, Share and leaving fade out over 0.4 s instead of cutting. |
| 8.3 | "the top and bottom plaintext is really out of place" | The lead-in line and the caption are small Inter text on a glow, from the prototype's web page, while everything else is 3D letters and objects. | The lead-in line becomes part of the title: set in the scene's display face, smaller, as a second line of solid letters. The caption keeps only the fact (the number and what it counts) on a sticker shaped like a label or ticket, in the scene's colours; instructions such as "Tap the tag" go, since the objects already show they can be touched (rule M1). |
| 8.4 | "some categories dont prominently display what song is being talked about and also show no cover" | Covers reach only seven scenes (song of the year, top five, top artist, album). The quirk facts (`ToyboxHabits.kt`) carry a song's title, but not its key, so no cover can be found, and the title sits in the small caption. 35 quirk facts name no song at all (for example "1,260 songs you quit just before the end", "Sunday stack", "18 hours in a day"). | Every fact carries the key of its song, and Riff hands the page that song's cover. A scene about one song shows its cover large and its title in display letters, with the artist. A scene about many songs names the most played of them ("most of all: …") with its cover. A scene about no song (times, days) stays without one. |

**Built and verified 6 December** on `phone-0.46.0` (merges `c6838ec1`, `9cfc684a`, `edf735d5`, fixes up to `687cb468`): 8.1 one top column with a fitted title; 8.2 a song per 3–4 scenes, 2 s two-player crossfade, next song buffered a scene ahead, cue at the loudest 5 s of the Automix analysis else 33% in (owner's 6 Dec spec, not 35%), 0.4 s fades on hold, share and leaving; 8.3 lead-in as smaller 3D letters, caption as a ticket with only the number (hidden when the title already says it), tap hints removed; 8.4 every song scene shows cover, title and artist, group scenes their most played song. Checked: `check_scenes.py` (0 findings on tall, small, tablet, wide), `test_toybox.mjs` (all 212 scenes), owner phone check on side-by-side Riff+ Debug ("all is good" for Living Background, SF Pro stats line, and Wrapped), full PR lane (`pr-20261206T123506Z`, `PASS_LOCAL`: 2,384 Riff / 2,578 Plus unit tests, 0 lint errors), and headless emulator lanes at `687cb468` (Riff API 31 80/80, Riff API 36 81/81, Riff+ API 36 81/81).

**Check after building:** the scene checker on all four sizes with no touching text; a listen on the phone through a whole story for the music; screenshots of every quirk scene with a song.

## Plan

The build plan for this list is [review-fixes-plan-0.46.0-2026-12-05.md](review-fixes-plan-0.46.0-2026-12-05.md) (written 5 Dec, not started).
