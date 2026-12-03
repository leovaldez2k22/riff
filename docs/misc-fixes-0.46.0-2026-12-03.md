# Visual changes and bugs for 0.46.0

Laid out by the owner one by one, 3 and 4 December 2026. **Finalized on 4 December** ("finalize the plan"): the order, steps and checks are in the [implementation plan](implementation-plan-0.46.0-2026-12-04.md), and this list stays the record of each design and decision. Nothing is built yet.

Also in 0.46.0, approved apart from this list: the year-end story "Toybox" (212 scenes, Riff's own listening only, from October 2026): https://claude.ai/artifact/3pncXJ6Gxjgid1n8F7DrAH, copy in `output/encore-variety.html`.

| # | Item | Where | Kind | Status |
|---|---|---|---|---|
| 1 | "See all" on an artist page crashes the app | Phone | Crash | Reproduced, cause found |
| 2 | Update available as a pop-up on Home, checked once a day | Phone | Feature | Logged, decided |
| 3 | Artist page: how songs and albums show | Phone | Visual | Look approved (3 December) |
| 4 | "See all" screen: how it looks | Phone | Visual | Drift approved, Posters as second view (3 December) |
| 5 | Podcasts: new layout, and video for episodes | Phone | Visual and feature | Look and Watch for episodes approved (3 December) |
| 6 | Radio: new layout, sound-only listening, station list | Phone | Visual and feature | Windows design approved (3 December); dial rejected |
| 7 | Home: new layout | Phone | Visual | Reopened ("Try Home again"). Approved for 0.46.0: today's speed dial stays; new shelves from Mixes down and the new moods button and sheet |
| 8 | Library: new layout | Phone | Visual | **Approved (owner, 3 December: "Yes, lock it in")**: field, with a list as second view; Downloads, On device and Encore open today's pages |
| 9 | Encore page: new layout | Phone | Visual | **Approved (owner, 3 December: "Yes, lock it in")**: the heap, and the redrawn lower half |
| 10 | Search: new layout | Phone | Visual | Design approved (3 December): large cover, then the list (round five) |
| 11 | Home screen widgets: new look | Phone | Visual | **Approved (owner, 4 December: "Yes, lock them in")**: eight widgets, Speed dial new |
| 12 | Queue: new look, with everything it does today | Phone | Visual | Look approved (4 December); must keep every current function |
| 13 | Android 12: the notification player keeps the old cover when the song changes | Phone | Bug | Logged; investigate during the plan |
| 14 | Android 12: glass keeps the background of the page before | Phone | Bug | Logged; investigate during the plan |
| 15 | Player: new icons for the bottom row, all on one line | Phone | Visual | **Approved (owner, 4 December): Two-tone** |

## 1. "See all" on an artist page crashes the app

**Owner (3 December):** opening an artist page and pressing "more" crashes the app.

**Reproduced** on the owner's phone (Riff+ 0.45.0, version code 38), first try: Search, Artists, ABBA, then "See all" beside Albums. The app closed within a second. The "More" under the biography works. Reopening Riff lands on Home and works, with "Stopped unexpectedly" in the mini player. The phone's crash log has the same exception five times on 2 December, 11:40:11 to 11:40:53.

**Cause (decoded with the 0.45.0 Riff+ mapping):** `IndexOutOfBoundsException: Index 0 out of bounds for length 0` at `ArtistShelfScreen.kt:90`, `key = { index, _ -> keys[index] }`. `cards` is Compose state, which the grid reads again as soon as it changes; `keys` is a plain value from the last composition. When the first page arrives, the grid is rebuilt with the new cards and the old, empty keys. A later page can fail the same way.

**Since:** d0a8e956 (12 November, item 5.3.2), so 0.40.0 and 0.45.0. The file is shared code, so both Riff and Riff+ have it.

**Reach:** every "See all" that opens the grid. Shelves whose link is a song list ("VL…") open as an ordinary collection, not this screen. Home's shelves use the same key helper but capture their list and keys together, so they are not affected. The Windows artist page takes each key from the card itself, so it does not have this pattern (read, not run).

**Fix direction:** give the grid one list that holds each card with its key, so the two can never differ. Keep the keys stable when a later page arrives (5.3.2's purpose).

**Test gap:** `ArtistShelfTest` covers parsing, routes and titles, never the screen. Needs a Compose test that goes from loading to a first page and then a second page, seen failing before the fix.

## 2. "Update available" as a pop-up on Home

**Owner (3 December):** show "update available" as a pop-up on the home screen; the check should happen once a day.

**Today (phone):**
- The daily check exists. `MainActivity.onResume` calls `UpdateChecker.checkIfDue()` (`UpdateNotice.kt`): at most once every 24 hours, only when Riff is opened or returned to, with "Check for updates" on (the default), and not on a metered network with Data saver on. A failed check also waits a day.
- The result is easy to miss. `RiffApp.kt:283` shows "Riff X is available" as a snackbar, for a few seconds, over whatever screen is open. It is marked as shown before it appears, and each version is shown once only. After that it is only in Settings, About.
- The download and install flow exists (`UpdateInstaller.offer`, `UpdateInstallHost`).

**Wanted:** replace the snackbar with a pop-up on Home, in Riff's frosted dialog style: the new version and the installed one, **Update** (the existing install flow, or the release page in a build that cannot install) and **Later**. Keep the once-a-day check and its setting.

**Proposed rules, for the plan:**
- It opens only when Home is showing and nothing covers it (player, sheet, another dialog, first-run sign-in); otherwise it waits for the next time Home shows.
- It counts as shown only once it is really on screen.
- An update found earlier shows from the saved result, without waiting for a new check, and never after that version is installed.
- The pop-up and the install confirmation ("Install X?") must not ask the same thing twice.

**Decided (owner, 3 December):** after "Later" the pop-up returns the next day. "Skip this version" silences it until a newer version (proposed with it, not objected to).

**Windows:** assumed out. The owner's decision stands that in-app updates are off there; the update notice card exists but nothing shows it, and the app makes no daily check. A pop-up that only links to the release page would be separate work.

**Tests:** `UpdateNoticeTest` covers the daily limit and one notice per version and changes with the rule chosen. New: the pop-up's conditions, buttons and return after a restart.

## 3. Artist page: how songs and albums show

**Owner (3 December):** change how songs and albums look on the artist page; asked for visuals based on the information YouTube provides.

**Visuals:** private canvas https://claude.ai/artifact/Vi23ZSU8X7xDncutPaueVa, pictures in `output/artist-page-options.png` and `output/artist-page-options-small-artist.png` (uncommitted). Real data for Tame Impala (everything) and Rock Burwell (no albums, biography or audience).

**What YouTube sends on the artist page** (signed-out requests, 3 December; ABBA, Tame Impala, Sea Power, Rock Burwell, Charli XCX): five top songs with artist, album, all-time plays and an explicit mark; albums with year; singles and EPs with year; videos and live performances as 16:9 pictures with views; similar artists with monthly audience or subscribers; monthly audience, total views, biography, and Play and Radio links. Any of it can be missing. Riff shows every shelf as the same square cards and drops plays, album names, views and audience.

**Limits:** top songs are in YouTube's own order, not by plays, and carry no length. Album years are often the reissue's (ABBA's *Super Trouper* says 2001), so no timeline. An album's song count and length need one more request per album.

**Directions:** (1) numbered list of five songs, a latest-album card, then shelves; (2) poster tiles with play counts and a two-column album grid with an Albums / Singles switch; (3) songs as a play-count chart and albums as a record shelf to swipe. All three add audience, Play, Shuffle and Radio to the header, use wide video pictures, and move the biography to the end. Recommended: 1's songs with 3's record shelf.

**Chosen direction (owner, 3 December):** 3, "mind blowing", with a request to improve it. Improved working prototype: private page https://claude.ai/artifact/F4p7AUr9vWdv28jQBVzk8z, copy in `output/artist-page-record-shelf.html` (uncommitted). **Approved by the owner on 3 December for 0.46.0.** What it does:

- Top songs: each row carries its own blurred cover, with a lighter bar in true proportion to plays, starting at the cover's edge. The highest count says "most played". The playing row shows a moving equaliser.
- Records: one shelf to drag, with an Albums / Singles & EPs switch; it loops from five records up. The background takes the front cover's colours. The disc peeks out, and rises and spins while that record plays. Singles have smaller discs tinted by the cover.
- Tapping the front record turns it over to its songs, with the same play bars, plays and length. Eight songs are shown, then "All N songs" opens the album page.
- The header shrinks to a bar with the name and Play. Videos and Live share one section with the first video large. Similar artists and the biography follow.
- "See all" on records and videos shows only when YouTube sends a link. Missing parts are left out: Rock Burwell has only three singles.

**Cost to plan for:** song count, length and the song list need one request per album. Load them when a record comes to the front and cache them. The blurred covers are tiny pictures scaled up, so Android 11 needs no blur effect.

**Open (owner):** whether the Windows artist page follows (it already has numbered top songs).

## 4. "See all" screen: how it looks

**Owner (3 December):** change how the "See all" screen looks; asked for visuals even though item 1's crash stops it opening on the phone.

**Today (read from `ArtistShelfScreen.kt`):** a plain grid of equal square cards with title and subtitle under a back heading. No count, no sorting, no way to move between albums and singles.

**Visuals:** working prototype of all three, private page https://claude.ai/artifact/WTAEJi1D6EeDjnv4hfnm2F, copy in `output/see-all-options.html` (uncommitted). Real discographies of Taylor Swift (32 albums, 92 singles and EPs), ABBA (17, 10) and Pritam (over 100 of each).

**What YouTube sends behind "See all"** (signed-out requests, 3 December; the same three and Tame Impala): the discography, 100 records a page, each with cover, title, type (Album, Single or EP), year and explicit mark. The page also has an Albums / Singles & EPs switch and four orders: Default, Recency, Popularity, Alphabetical. Riff uses neither. Each switch or order is one request.

**Limits:** no total when there is a second page, so "100+". No song counts, lengths or plays. Popularity is an order without numbers. ABBA's years are often the reissue's, so no grouping by year.

**Directions (all have the count, the Albums / Singles & EPs switch and Popular / Newest / A to Z):**

1. Spines: each record is a spine in its cover's colour, thicker for albums than for singles. Tapping pulls it out to show the cover, disc, Play and Open. Recommended: the most titles on screen, and it does not repeat the artist page's shelf.
2. Wall: covers edge to edge, the first one largest and the next two larger. A to Z uses equal sizes. Titles sit on the covers and can clash with the cover's own lettering.
3. Crate: one sleeve at a time, scrolled like digging through a box, with a strip of cover colours to drag. The most striking, the slowest for finding one record, and close to the artist page's shelf.

**Owner's answer to the first round (3 December):** none of the three hit the spot; Wall was the most preferable. Asked for another design or a better Wall.

**Approved by the owner on 3 December for 0.46.0: Drift ("magnificent").** Second round: working prototype, private page https://claude.ai/artifact/MwDDNPSPks6L4941m3HfVR, copy in `output/see-all-wall.html` (uncommitted). Same three artists.

- **A, Posters (Wall improved):** each cover fades into a band of its own colour that holds the name and year, so text no longer sits on the art. The first record fills the width, the next two to six are half width, then a repeating rhythm of small and double-size tiles. A to Z and Colour use equal tiles.
- **B, Drift (new):** every cover on one field, dragged in any direction with a flick and a snap. The middle cover swells and the background takes its colour. The most popular record starts in the middle and the rest spiral outwards in order; the caption says its place ("5th most popular", from YouTube's order).
- **Both:** tapping a record lifts it off the wall into a card with the disc, song count, length, its four most played songs with play bars, Play, and "All N songs". New order "Colour", worked out from the covers. A button in the header flips between A and B.
- **Recommended:** ship both in one screen, opening on Drift, with Posters one tap away for finding a record by name (A to Z exists only there).

**Costs:** the lifted card needs one request per record, as on the artist page (item 3), made only when it is tapped. Colour order needs every cover downloaded first. Drift needs its own drag surface instead of a lazy grid: draw only the covers on screen, load the next 100 as the edge nears, and give TalkBack an ordinary list. On short phones the rows above and below the middle fade under the header and caption.

**Other "See all" links:** song and video lists ("VL…") open as an ordinary collection, not here. "Live performances" and "Playlists by" links returned an empty page signed out for every artist tried that had them; check signed in, and hide the button if it stays empty.

**Order:** opens on Popular, as in the approved prototype.

**Decided (owner, 3 December):** Posters stays as a second view behind the header button; Drift opens first. A to Z exists only in Posters.

## 5. Podcasts: new layout, and video for episodes

**Asked (owner, 3 December):** revamp every category in Home, one at a time, starting with Podcasts. Podcasts do not show the video: can it be an option? Also a new layout in line with items 3 and 4.

**Today (seen on the owner's phone and in `MediaExploreScreen`, `ProviderCatalogRepository.podcastSections`):** rows of square cards. Episode pictures are wide, so the square crop cuts faces and words off. Titles are one line. Riff drops the show's name, length, views and description, although YouTube sends them all. A show opens as an ordinary collection.

### Video

**Answer: yes, for episodes.** An episode's ID is the ID of its YouTube video, so nothing has to be matched.

- **Checked on 60 episodes of 10 shows (metadata and stored frames, 3 December):** 55 have a moving picture. The other 5 are all from Against the Rules, where the video is one still picture. A separate check of 20 episodes of 10 shows found 720p or better on every one.
- **What Riff already has:** `provider.resolve(videoId, video = true)` (up to 720p, 360p on Low), the video surface (`NativeSongVideo`), and the `video` argument of `playRealTrack`. Only live radio uses them now.
- **Why there is no button today:** "Play video" was removed on 15 October (98d20502, Q17A), at the owner's wish, for songs. `PlayerFixesTest.thePlayerHasNoVideoButton` and `PlayerFixesDeviceTest` guard it. The proposal is episodes only; songs stay as they are, and those tests narrow to songs.
- **Data, median of 20 episodes, estimated from the stream bitrates plus about 130 kbps of sound:** sound only about 60 MB an hour, 360p about 105 MB, 720p about 165 MB (the busiest episode about 440 MB).
- **Not tested:** playing an episode's video inside Riff itself. Do this first when work starts: start, seek, switch Listen and Watch in both directions, screen off, background, Cast, Bluetooth.

**Proposed behaviour:** Listen | Watch at the top of the player for episodes. Switching keeps the place (the removed code did this with `playback.restoreAudio(track, position)`). Riff remembers the last choice. Leaving the app or turning the screen off continues as sound. On mobile data Riff starts with Listen until Watch is tapped. Full screen turns sideways. An episode whose stored frames do not change says "Sound only" and has no Watch.

### Layout

Working prototype, private page https://claude.ai/artifact/R2L9w9LeYpyMnvRfsvMM3m, copy in `output/podcasts-film.html` (uncommitted). Ten real shows, six episodes each, with real pictures, lengths, dates, views, chapters and frames. The frames stand in for moving video; there is no sound.

1. **The film stage (top):** the newest episode of each show as a wide picture, swiped sideways in an endless loop; the page takes the front episode's colour. Under it runs a strip of film made of the episode's own frames, and the front picture moves through them. Pulling the film looks inside the episode, names the chapter, and sets where Listen or Watch starts.
2. **Carry on:** episodes left part way, with time left. Absent when there are none.
3. **How long have you got?** A ruler dragged to the minutes you have. Every mark on it is an episode at its real length; the three that fit best are listed below, from different shows where possible.
4. **Shows for you:** covers on a turning shelf. Then YouTube's own topic shelves (Soccer, News and so on) with wide pictures, two-line titles, show, length and age. Then Find a podcast. The topic chips stay; a chip changes the stage, ruler and shelves.
5. **A show:** cover, author, description, the newest episode large and moving, then the rest with bars for length and how far you got, then older episodes (20 a page).
6. **The player for episodes:** show cover when listening, wide picture when watching, the film as seek bar, back 15 and forward 30 seconds, speed, and chapters with bars for their length.

**Costs and limits**

- The frames (storyboards) and chapters come from YouTube's data for the single episode, one request each. Ask only for the front episode and the one playing. Riff reads neither today; check that its own client gets them. Chapters are read from the times in the description; 49 of the 60 had them. Without frames the card shows its ordinary picture and a plain seek bar; without chapters that list is left out.
- Frames are small (320 x 180) and look soft at full width, so they are only the preview, never the video.
- "Newest episode of each show" needs one request per show (cache with the page). The shelf YouTube sends has only the shows' names and covers.
- Carry on needs Riff to keep a place per episode: `ContentMigration.kt` removed the old store (`podcast_progress`). YouTube also sends how far you got, signed in; check how reliable it is.
- Topics other than "For you" are a search for "<topic> podcasts" today; keep that as the source.
- The moving preview stops with reduced motion, off screen, on Data Saver and while something covers the page. TalkBack gets an ordinary list of episodes and sliders for the film and the ruler.

**Approved by the owner on 3 December for 0.46.0:** the film-stage layout, and Listen / Watch for episodes only (songs stay sound only). **Later:** the other Home categories, one at a time, and whether Windows follows (video is excluded there, D9).

## 6. Radio: new layout, sound-only listening, station list

**Asked (owner, 3 December):** Radio is the next Home category after Podcasts.

**Today (read from `MediaExploreScreen`, `RadioCatalog.kt`, `liveStationsFresh`; the phone was locked, so not looked at again):** 42 hand-picked YouTube channels in 10 categories. Each channel that is live becomes a row of 180 dp square cards, so wide live pictures are cropped. The station's listener count is dropped. "Featured" is the first channel of each category.

**Found while checking (3 December)**

- **The station list has gone stale.** 25 of the 42 channels were on air, with 148 live streams between them. Synthwave, Classical & piano and Indian music had none at all.
- **Radio always fetches video.** Every live station resolves with `video = true`, and nothing in the app turns the video track off, so it very likely keeps downloading with the screen off. 12 of 12 stations checked also offer sound-only tracks. Estimated from the bitrates YouTube lists: up to about 1.1 GB an hour at 720p, against about 60 MB for sound. Not measured in the app.

**First design, rejected (owner, 3 December: "i dont like the dial design"):** one big dial with every station on it, static between stations, five preset buttons. Private page https://claude.ai/artifact/62qXLmB1GfkviSvNT7gc7K, copy in `output/radio-dial.html`. Do not bring the dial back.

**Second design, windows:** working prototype, private page https://claude.ai/artifact/6nE2Ycr3Cs5GcvJwpoM9V5, copy in `output/radio-windows.html` (uncommitted). The same 69 real stations from 30 channels, with their live pictures and listener counts of that moment. The pictures stand still and there is no sound.

1. **The building.** Every station on air is a lit window showing its live picture, and its light falls on the wall in the picture's colour. Each category is a floor; its most listened-to station has the big window; fewer listeners, dimmer light. Channels from the list that are off air are dark windows with their names. The chips go to a floor and follow the scroll. The sky is night, dusk or day by the phone's clock. The lights come on one by one when the page opens.
2. **Stepping in.** Tapping a window flies through it: the window opens out to the whole screen and the station starts. Going back flies out to the same window, which is ringed in pink while it plays.
3. **The room.** The live picture fills the screen and drifts slowly from side to side; dragging sideways looks around. Swiping up or down goes to the next room, past the floor between them, which names the category when it changes. The room is dim until the new station is heard, which covers the loading, and dims when stopped.
4. **Listen | Watch** as for podcasts (item 5). Listen keeps the still live picture; Watch shows the video as a whole wide picture; full screen turns sideways.
5. **Your rooms:** the heart keeps a station on the top floor. Saved on the phone.
6. The room replaces the player for stations. At street level, a lit shop opens Search for more live stations.

**Proposed with it**

- **Listen is the default and fetches sound only.** Watch fetches the picture. Screen off or app in the background drops to sound.
- **Sort each stream by its own title, not its channel.** Lofi Girl alone has 22 streams, including classical, synthwave, jazz and sleep; that fills empty categories without new channels.
- **Refresh the list.** Candidates checked on air: Nightride FM (synthwave), Odd Eagle and Relaxing Piano (classical and piano), Akashvani's Raagam (All India Radio's Indian classical channel), Star Music India (Tamil). At most three streams per channel and category in the building, two for NDTV, WION and Relaxing White Noise.

**Costs and limits**

- The whole building needs every channel's page (42 requests now, three at a time). Show the cached one at once and light the windows as they answer. Build it as a lazy list, one floor at a time.
- The room needs the large live picture (1280 x 720, about 60 to 100 KB each); load it for the room and the ones above and below only, and small ones for the windows.
- Counts and pictures age: refresh them with the page. YouTube's live pictures (`maxresdefault_live`) existed for all 69; fall back to the ordinary one.
- A kept station that is off air stays as a dark window and says so. Live streams get new IDs when restarted, so Your rooms stores the channel and title and look the stream up again.
- Reduced motion: no flight, no drifting, no lights coming on. TalkBack gets each floor as an ordinary list, and buttons for the room above and below.
- Some live pictures have text on them, and the full-screen crop cuts it; looking around or Watch shows all of it.
- **To test first when work starts:** that Riff's own route can play sound only and switch to the picture without a gap; data with the screen off before and after; Cast.

**Approved by the owner on 3 December for 0.46.0:** the windows design, with sound-only Listen as the default and the refreshed station list as proposed above. **Later:** Home and Library, and whether Windows follows.

## 7. Home: new layout

**Asked (owner, 3 December):** Home is the next one after Radio.

**Today (read from `HomeFeedScreen`, `HomeFeedPolicy.kt`, `homeSectionsFresh` and the repo's screenshots; the phone was in use, so not looked at):** mood chips; "Hello" and a speed dial of 27 songs in three pages of nine equal squares; in Riff+ "Made from your listening"; then YouTube's shelves, Quick picks as small rows and every other shelf as the same row of 150 dp squares. The line YouTube sends with some shelves ("Snug music that feels like a hug") is dropped.

**First design, fly-through (owner, 3 December: "i like it but can you hook me up with another design"; still a candidate):** working prototype, private page https://claude.ai/artifact/NijxFRse9AU1UABQbA1L2S, copy in `output/home-flythrough.html` (uncommitted). Songs are a sample: ones visible on the owner's Home in the repo's screenshots, filled up by search. Covers, names, the mood shelves and "Cosy season" are real (signed-out YouTube Music, 3 December). The mixes, and which songs are forgotten or pinned, are made up. No sound.

1. **Shelves hang one behind the other.** The shelf you are at fills the screen in large covers, and the next ones show small and dim below it, in the distance. Swiping up flies forward: the covers rush past and the next shelf comes up. It always stops at a shelf; a hard flick passes several.
2. **Sideways is more of the same shelf,** page by page, nearer covers moving faster than far ones. Tilting the phone shifts the depth slightly.
3. **Each kind of shelf has its own arrangement.** Speed dial: nine covers at different depths with a big one in the middle, three pages, pins first as today. Mixes: one large cover with its songs floating behind. Quick picks: four large covers with title and artist. Forgotten favourites: grey in the distance, colour returns as you reach them. Albums: a ring you turn. Playlists: five, two of them large.
4. **The page takes its colour from the cover in front.**
5. **One tap still plays a song,** with a pink edge on the one playing. A tap on an album or playlist, and holding any cover, brings it towards you with the usual menu.
6. **A mood** flies you out of the old shelves and into that mood's own.
7. **Pulling down** at the start flies back and in again with fresh songs.
8. **The shelf's name is the heading;** tapping it lists every shelf to fly straight to, and has "Show as a list": ordinary rows, as today.

**Keeps its place:** the account picture (Settings), pins, not-interested and podcast filtering, the 6 AM and 6 PM refresh, Recently played when there is no Listen again shelf, the Sunday Encore card (a shelf of its own after the speed dial), the owner's name in the greeting, "Go to downloads" when offline.

**New with it:** a play button for shelves of songs, and YouTube's own line above the shelf's name when it sends one.

**Costs and limits**

- One number forward and one sideways per shelf place every cover, so it can be drawn with `graphicsLayer` alone. Compose at most the shelf in front, the one leaving and two ahead; covers in the distance use small pictures. Measure on the owner's phone and on API 30 before settling it.
- The speed dial is ready at once, but Home now waits for the fresh feed. Show the speed dial first and let YouTube's shelves arrive out of the distance.
- Covers without a title under them cut long names at two lines.
- Short screens show six, two and three covers instead of nine, four and five.
- Large shelves: today's limit of 12 cards stays. Home signed in can have many shelves; the heading's list is the quick way through.
- Reduced motion: pages change without flying. TalkBack always gets the list.
- **Open:** where the mood's photo backdrops (`MoodPhotos`) go, behind everything or dropped in favour of the cover's colour.

**Second design, rejected (owner, 3 December: "i didnt like pop up book"):** every shelf a page of a pop-up book, the covers standing up as it turns. Private page https://claude.ai/artifact/QM3dqMWJDvHfdaygx6MJfV, copy in `output/home-popup-book.html`. Do not bring the book back.

**Third design, the living wall, rejected (owner, 3 December: "still not feeling it"):** working prototype, private page https://claude.ai/artifact/BAijmx1n3QJ37qsjMjRcPF, copy in `output/home-living-wall.html` (uncommitted). Same sample songs, menus, moods and list view as the first.

1. **All of Home is one wall of covers, edge to edge,** scrolled as usual. The shelves follow each other with their names between them.
2. **The wall swells where you are.** The row passing the middle grows, and in it one cover opens to its full picture with title and artist while its neighbours narrow to strips. Scrolling sends the swell through the wall like a wave.
3. **Sliding a finger sideways** opens the covers under it, in any direction, with a light tick for each.
4. **All 27 speed dial songs are on the first screen,** pins first, each one tap away; today it is nine at a time. The cover tapped opens as it plays, with a pink edge.
5. **Mixes** open largest, with their name. Forgotten favourites are grey and get their colour as they open.
6. **Left alone, the wall opens another cover every few seconds.** It stops while touched, off screen and with reduced motion.
7. **A mood, or pulling down,** folds the wall up and unfolds it with new covers. The page takes the colour of the open cover.
8. Holding a cover brings it forward with the usual menu. Tapping the greeting lists the shelves and the plain list.

- **Costs of the wall:** three numbers (scroll, open row, place across) give every cover its box, so one Canvas can draw it from cached bitmaps, without nested layouts or 3D. The simplest of the three to build. Near 60 frames a second in a desktop browser; not tried on a phone.
- Only the open cover shows its title; the rest are known by their pictures. Playlist covers carry their own names.
- Strips beside an open cover can be narrower than the 44 dp touch size (about 15 to 40). Sliding opens them first; in the app a tap should take the nearest cover, and TalkBack always gets the list.
- Two songs from one album look the same until opened.

**Fourth design, rejected unpublished (owner, 3 December: "i dont like it alreaady"):** covers standing in a lake at dusk. Do not bring it back.

**Parked (owner, 3 December: "leave home for now"), then reopened the same day.** At that point the fly-through was the only candidate; what it needed was not said. Whether Windows follows is open too.

### Fifth design: a large cover, the speed dial under it (shelves and moods liked, top rejected)

The owner reopened Home after approving Search. Prototype: https://claude.ai/artifact/UpJjRWeGdmAzFfYopUmVSm (copy: `output/home-cover.html`). It follows the approved Search: one large cover, then practical rows.

- **Top:** the speed dial song in view, its cover uncropped at full width. Swiping goes through all 27. Below it: name, artist, Play or Pause.
- **Speed dial:** two rows of covers with names under the large one, about eight on screen, the rest sideways. A tap plays the song and its cover grows into the top.
- **Shelves:** Mixes for you, Quick picks (pages of four rows, Play all), Forgotten favourites (grey until reached), Albums for you, then YouTube's own shelves.
- **Colour:** the page takes the colour of the cover in view.
- **Moods:** a button at the top left opens a sheet of mood tiles. A mood replaces the cover, the rows and the shelves with its playlists.
- **Refresh:** pulling the cover down.

Not drawn, but must be kept from today's Home: the greeting with the owner's name, pins first, not-interested and podcast filtering, the 6 AM and 6 PM refresh, Recently played when there is no Listen again, the Sunday Encore card, "Go to downloads" when offline, at most 12 cards a shelf, and long-press menus. The account button is drawn. The greeting and the Encore card still need a place.

Needs: cover art of about 1,080 px for the top; smaller images elsewhere. Colours come from each cover once and are cached. The growing cover is one image scaled and moved, with no blur, so Android 11 can draw it.

Made up in the prototype: which songs go in the mixes, and which songs are forgotten. The songs, playlists and shelf names are real samples. Tested in a desktop browser only (60 fps, no long frames, 360 to 1,280 px wide), not on a phone or in Compose.

Open: whether the owner wants it; where the greeting and the Encore card go; what happens to the `MoodPhotos` backdrops; whether Windows follows.

**Owner:** "i like the design from mixes down and i like the moods implementation, although the art and speed dial, i am not a fan off." Keep the shelves from Mixes for you down, and the moods button and sheet. Drop the full-width cover and the two rows of small covers; never bring them back.

### Three new tops (rejected)

Prototype: https://claude.ai/artifact/L13XrpGcyo5mpaEVkaymiU (copy: `output/home-tops.html`). Same shelves and moods. The moods button, the account button and the greeting are now above the speed dial, which comes in three versions:

- **Swap (recommended):** pages of six, one large cover (232 dp) and five small (111 dp), all with names. A tap plays a small one and it trades places with the large one. The trade is only visual: the stored order and the pins do not change. 27 songs make five pages.
- **Drift:** two rows of 150 dp covers gliding slowly past each other. A touch stops a row, a drag moves it, a tap plays. It stands still with reduced motion and should stop when off screen.
- **Fan:** one 251 dp cover with its neighbours fanned out behind it, like the mix cards. Swipe, or tap one at the side. It goes round without an end. Only one name shows at a time, so it is the slowest way to a certain song.

In a mood, the same top shows that mood's first shelf of playlists, under that shelf's name. Pulling down gives fresh picks.

The greeting now has a place; the prototype leaves out the owner's name. The Sunday Encore card still needs one. The "must be kept" list above still applies.

Tested in a desktop browser only: about 60 fps, with a few longer frames (up to 67 ms) in the last run; 360 to 1,280 px wide; touch, mouse and reduced motion. Not on a phone or in Compose.

### Decided for 0.46.0

**Owner:** "we must admit defeat and admit that the original speed dial is the best. keep the rest of the design, but change the speed dial to the original one. dont have to generate a visual for that, we already have the idea nailed down."

- **Speed dial:** exactly as in the app today (27 songs, three pages of nine, pins first). Swap, Drift and Fan are dropped. Do not propose another speed dial.
- **New:** the shelves from Mixes for you down, the page taking the colour of the cover in view, the moods button and sheet, and pulling down for fresh picks, as drawn in the two prototypes above.
- **Order:** moods button and account button, greeting, speed dial, Mixes for you, Quick picks, Forgotten favourites, Albums for you, YouTube's own shelves.
- No further visual is needed.

To settle in the implementation plan: what a chosen mood shows in place of the speed dial (proposal: its first shelf of playlists as a normal large shelf); where the Sunday Encore card goes (proposal: between the speed dial and Mixes for you); the `MoodPhotos` backdrops (they no longer fit a page coloured by its covers); whether Windows follows.

## 8. Library: new layout

**Asked (owner, 3 December):** "lets design library".

**Today (`AccountLibraryScreen`, `LibraryShortcuts.kt`, `docs/images/library.png`):** the title with a History button; chips All, Songs, Liked songs, Playlists, Albums, Artists, Podcasts, History; Downloads and On device tiles; the Encore card; then one list of rows with 48 dp covers, in YouTube's order, with Load more.

**Two designs on one page:** private page https://claude.ai/artifact/GDRvTAjH9iUWFPcEsuhPTf, copy in `output/library-two-ways.html` (uncommitted). A sample library: some items seen on the owner's, the rest filled up from YouTube Music.

1. **Pile (recommended).** One cover as large as the screen allows, uncropped, with the next ones waiting behind it, and the list below in large type. The list's scroll position turns the pile: covers leave sideways as rows pass. Flicking the covers scrolls the list. The page takes the cover's colour as it goes.
2. **Field.** Drift for the whole library: artists are round, the rest square. Choosing a kind sends everything else away and gathers that kind round the middle, most recent first.

**Both:** Downloads and On device become chips, Encore and History buttons beside the title, so the covers start at the top. Tap a song to play it, tap anything else to open it, hold for its menu. A round button plays an album, artist or playlist without opening it (new). Liked songs, Songs and Downloads get Shuffle; Playlists gets New playlist.

**Must keep (not all drawn):** Load more, songs saved only on this phone, Phone playlists, the sign-in link, loading, error and empty states, the download count and progress, and the Encore card's "1 h 34 m this week".

**Costs and limits**

- The pile is one scroll position and about six covers in `graphicsLayer`; no blur, so Android 11 looks the same. The field reuses the Drift layout of item 4.
- The pile shows about three names at once, the field one. A large library needs a way to jump (fast scroll, or a plain list); not drawn.
- Long names are cut in the pile's rows.
- 60 frames a second in a desktop browser; not tried on a phone. TalkBack gets the list.

**Owner, 3 December:** "field is better", another design wanted too, and Downloads, Encore and On device as separate tabs. Worry: every preview so far looked 3:4, the phone is 9:20.

**Round two:** private page https://claude.ai/artifact/AXqES8PRvUaSvnQwFQ29FX, copy in `output/library-round-two.html` (uncommitted).

1. **Four tabs under the title: Saved, Downloads, On device, Encore.** They replace the two tiles and the Encore card. Saved keeps the kind chips, Downloads shows its count and Shuffle, On device asks for access when needed, Encore shows this week's time and opens Encore. Not drawn: downloads in progress, a list of files on the device.
2. **Field** as in round one, under the tabs.
3. **Spiral (new).** Covers wind round the height of the screen; dragging turns and climbs at once and brings the next cover to the front. From 12 items it loops; shorter lists have ends, so the space above the first is empty. One number, about ten covers, `graphicsLayer` only.

**Screen shape.** The preview frame shrank with the browser window, which made phones look squat. Round two uses a fixed 393 x 873 frame (9:20), scaled to the window, with a Full screen button on phones. The artist page, Drift, Podcasts, Radio and the Home fly-through were opened at 9:20 as well: `output/designs-at-9-20.jpg`, first screens only, nothing broken. Use a true 9:20 frame for every later preview, and check each on the owner's phone before building.

**Decided (owner, 3 December): "field is the way to go but downloads and songs on device should still behave like playlist(i.e current design) after clicking on them."** The pile and the spiral are dropped.

- **Approved as final (owner, 3 December: "Yes, lock it in").**
- **Final prototype:** same private page as round two (now showing only this), copy in `output/library-field.html` (uncommitted).
- **Downloads, On device and Encore are three buttons under the title** instead of tabs, since each opens a page; each keeps its live line from today's tiles and card (song count or downloading, file count or "Allow access", this week's time). There is no Saved tab any more: the field is the Library itself.
- **`DownloadsScreen`, `OnDeviceScreen` and Encore stay as they are,** reached and left as today. Nothing to redesign in them.
- The field covers Saved only: All, Albums, Artists, Playlists, Liked songs, Songs, Podcasts. History stays the button by the title.
- **List as second view (owner, 3 December: "Yes, add a list").** A button by the title switches between field and list. The list shows the chosen kind as rows with 58 dp covers, a search box, and Recent or A to Z (ignoring The, A, An); play and menu on each row. Coming back, the field stands on the item last opened. Proposed: Riff remembers the view last used, and TalkBack starts on the list.
- **Liked songs is also a playlist (owner, 3 December).** It stands first in Playlists, in both views, and appears in All, and keeps its own chip. It opens like any playlist (`VLLM`), with today's cover (`liked_music_art`). Its menu has no rename, delete or remove. YouTube normally sends it with the playlists; the app must put it first, and add it when YouTube leaves it out, without showing it twice.
- **Cost of search and A to Z:** YouTube sends the library page by page, so both must load the remaining pages first, or say that they cover only what is loaded.
- **Still to settle in the plan:** Load more, songs saved only on this phone, Phone playlists, signed-out, loading, error and empty states.

## 9. Encore page: new layout

**Asked (owner, 3 December):** "now lets revamp the encore page". This is the statistics page opened from Library, not the year-end story (Toybox), which is approved separately.

**Today (`EncoreScreen.kt`, `EncoreCharts.kt`, `docs/images/encore.png`):** a column of cards: time and counts, bar chart, 24-hour clock with a week heat map, top lists, habits, calendar, milestones, then settings.

**Design, the heap:** private page https://claude.ai/artifact/XNP7yJx5Fg9cBws3xWMwfC, copy in `output/encore-heap.html` (uncommitted). Covers and names are real, all listening is made up.

- **The covers are the statistic.** What you played in the period drops in and piles up at the bottom of the screen. A cover's area follows its listening time, with a smallest size of 46 dp so it can be tapped, and a largest. At most 14 covers, 13 artists.
- Tap a cover: it comes forward with time, plays, first played, Play and Open. Drag one sideways to pick it up and throw it; an upward drag scrolls. Tilting the phone slides the heap (a button in the prototype, since the preview cannot read the sensor).
- **The counts are the switch:** "15 songs", "13 albums", "13 artists" replace the line of text and choose what falls. Artists are round and roll. Opens on albums, so no cover appears twice.
- Changing the period opens the floor; the old covers drop out and the new ones fall in. The page takes its colour from the most colourful of the top three.
- **A period still running is compared with the same point of the one before** ("53 m less than by now last week"), instead of with the whole of it.
- **Below:** the bars with each day's most played cover on top (tap to open the day); the clock in one colour; "Only you did this", facts in words (most repeats in a day, latest hour, most skipped, longest session, new artist, finished, streak, night owl); top list for the chosen kind; the calendar wearing covers; milestones; play, playlist and CSV; forgotten favourites. Settings move behind a button beside the title. The story ring stays.

**Must keep, not drawn:** genres, On this day, the week heat map, sources, long press on a period for its story, the hold menu on rows, the estimated-time note, "Find genres" progress, and the loading, empty and history-off states. Early bird, Loyal and Explorer are not drawn; Night owl is.

**Costs and limits**

- Needs a small 2D physics step for about 14 bodies. The prototype uses Matter.js. On Android either a small own solver or a library such as dyn4j (check licence and size against the small-APK rule). It must stop when the heap is at rest, off screen, or in battery saver.
- No blur or shaders, so Android 11 looks the same. With animations off the heap appears already settled. TalkBack reads the covers in order of time.
- Very uneven listening: one cover is capped and the smallest are raised to 46 dp, so those sizes are not exact. The list below has the figures.
- 61 frames a second in a desktop browser at 9:20; not tried on a phone.

**Owner, 3 December: "this is great, keep the design but improve the design towards the bottom of the page, its a bit lackluster still".** The heap and everything above it stay. Same private page and copy, lower half rebuilt; this replaces the "Below" list above.

1. **Biggest day (or month).** One large cover per day, flicked sideways; the bars under it are the slider. Tap the cover to open that day. Not shown for Day.
2. **Clock.** Turning the ring changes the hour; the middle shows what was played most then, and the light behind follows that hour's sky. Opens on the hour with the most listening. The ring takes the touch, so a page scroll must start elsewhere.
3. **Only you did this.** Full-width cards that slide over one another, each acting out its fact: repeats fan out, a long session recedes into the distance, the latest hour is moonlit, skips fly off, the share finished stays in colour.
4. **Top list.** Large numerals standing behind the covers of 1, 2 and 3, then rows; See all as before.
5. **Every day.** Each day's cover is as large as its listening, with the date under it (Month, Year, All).
6. **You used to love these.** Covers are dark and grey until they reach the middle.
7. **Milestones are coins.** Reached ones are metal, catch the light as the page moves, and turn over to show the date. The next ones fill up. They count all listening, whatever the period. 100 and 10,000 plays, 10 artists, and 3 and 7 days in a row are new, beside today's.
8. **End.** The top songs fan out as the page ends, and fold together on Play.

Costs: scroll and drag drive scale, rotation, greyscale and brightness only, with no blur or shaders. The coins need a sweep gradient. With animations off everything stands still in its final place. 60 frames a second while scrolling in a desktop browser; not tried on a phone. The list of things to keep but not drawn is unchanged.

**Approved as final (owner, 3 December: "Yes, lock it in").** Still to settle in the plan: where genres, On this day, the week heat map and sources go, and the loading, empty and history-off states.

## 10. Search: new layout

**Asked (owner, 3 December):** "now lets revamp the search page".

**Today (`CatalogSearchScreen`, `SearchSuggestions.kt`, `SearchHistory.kt`, `LyricsSearch.kt`):** title, text field with voice and clear, chips (All, Songs, Albums, Artists, Playlists, Podcasts, Videos, Lyrics), recent searches as lines of text, suggestions (up to six searches and three results) while typing, a Relevance or Title chip, a top-result card for an artist or album, then one list of rows and Load more.

**Design, the crowd:** private page https://claude.ai/artifact/SksnbtryqCJ5KwuGr7zFDJ, copy in `output/search-crowd.html` (uncommitted). Searches a sample of 277 real items; the suggestions are real ones from YouTube Music.

- **Nothing typed.** Covers stand in rows like a crowd. In front, large, the last things found, with "You typed ...". Swipe the front row; tap one to open it; tap a cover at the back and it comes to the front. Clear, and a cross on each. The crowd nods while music plays.
- **Typing.** With every letter the matching covers step out of the crowd; the best match stands in the middle, the next ones beside it in turn. A tap opens it at once. Suggested searches are chips above the field. Nothing found: the crowd shakes its head.
- **The field is at the bottom**, over the mini player, and rides on the keyboard. It leaves while scrolling down results and returns on scrolling up.
- **Search key.** The cover in front grows into the top result, with Play and Open (or Start radio), then songs, albums, artists, playlists, podcasts and videos in sections. See all or a chip shows one kind, with Best match or A to Z.
- **Voice.** The crowd leans in while it listens, and the words appear large.
- **Lyrics.** The typed words stand large inside the line they come from, with the song under it. The prototype draws the other words as bars: no real lyrics.

**What it needs**

- **Recent searches have no picture today:** only the text is stored (30 per account). Opening a result would also store that result with its text (title, kind, id, cover address). Older entries, and searches where nothing was opened, have only text and need a plain look (not drawn). Wi-Fi sync, export and import carry the text only; either extend the format or leave the picture on the phone.
- **Where the crowd comes from:** covers Riff already has (Home, Library, Encore). No new requests. Signed out with nothing cached there is no crowd: the field and the question alone.
- **Speed of typing:** suggestions come 200 ms after the last key, with up to three results; the full search 450 ms after. So at first three covers can step forward and the rest follow. With "Search suggestions" off, only after the full search. The preview answers at once because it searches its own sample.
- Each result's cover must load before it steps forward, or it arrives as its colour.
- The flat result list is grouped by kind on the phone; "All" returns few of each, so See all asks with that filter, as the chips do today.

**Must keep (not all drawn):** the best-song merge (5.6.2), old rows dimmed while the next answer loads, Load more, microphone permission and voice messages, errors and sign-in, putting a suggestion in the field without searching (here a tap does both), the row menus, coming back to the same results.

**Costs and limits**

- About 45 covers moving on springs, with scale, rotation and darkness only, so Android 11 looks the same. 57 frames a second in a headless desktop browser, with a few long frames while covers load; the heaviest of the new pages, so measure it on the phone first. The crowd stops when results are shown, with animations off, and in battery saver.
- With the keyboard open one match is read at a time and two more are half seen; today's list shows more names at once. Suggestions and the Search key are the way to a list.
- TalkBack gets the front row as a list; the crowd is hidden from it.
- Not tried on a phone.

### Round two: bands

**Owner on the crowd (3 December):** "i have a few concerns. even disregarding the slower nature in the app, what would happen to other results with similar names", then "Show another design". In the crowd only the middle cover shows its name while typing, so songs that share a name, or a cover, are hard to tell apart.

**Design, the bands:** private page https://claude.ai/artifact/SHUivXKAMqHUteTgSzNUyq, copy in `output/search-bands.html` (uncommitted). A sample of 375 real items, including what YouTube Music finds for hello, stay, home, dreams and dancing queen. Six well-known songs were put first by hand (Adele's and Lionel Richie's "Hello", for example), so the order is not exactly YouTube's.

- **Every match is a full-width band** in its cover's colour, with the whole cover, its name and its artist. The likeliest is the tallest. Bands that no longer match close up as you type. With the keyboard open four matches are readable at once.
- **A shared name is written once**, large at the top, with how many share it. Each band then leads with what differs: the artist, then the version (Live, feat.), album and length. This starts when at least two artists share the first result's name; text in brackets or after a dash is ignored when comparing.
- **Drag up and down:** the band you reach opens up. A tap on any band opens or plays it.
- **Nothing typed:** the last finds are bands, with "You typed ...", a cross on each, and Clear.
- **Search key:** the top result large, then "Also called Hello" with the artists first, then other songs, albums, artists, playlists, podcasts and videos.
- **Voice:** the bands rise and fall like an equaliser. Lyrics, the field at the bottom and the suggestion chips are as in the crowd.

**What it needs:** the points on recent searches, speed of typing, grouping by kind and "Must keep" above hold here too; the points on the crowd itself do not. Album and length must reach the band (YouTube's song results carry them; albums often have neither, and some songs no album). Until the full search answers, Riff can only fill three bands from suggestions, plus what it already has on the phone (recent finds, Library, downloads) if we search that at once. The shared name appears when the second song with it arrives, so the bands move down once.

**Costs and limits:** about ten bands with a moving height, no blur, so Android 11 looks the same; 59 frames a second in a headless desktop browser, lighter than the crowd. TalkBack reads it as an ordinary list. Two versions by the same artist with the same album and length still look alike. Not tried on a phone.

### Round three: rings

**Owner on the bands (3 December):** "more practical, but i want another design".

**Design, the rings:** private page https://claude.ai/artifact/SXfTK8M3YZPdpLBCDHMJjh, copy in `output/search-rings.html` (uncommitted). The same 375-item sample as the bands, with the same six songs put first by hand.

- **The matches stand in rings of large covers, one ring above the other.** Swipe sideways to turn a ring, up or down for the next. The far side of the ring shows behind the front cover, darker.
- **With every letter** the covers that no longer match fly past you and the new ones swing in.
- **A shared name gets a ring of its own:** "Hello", large, with "11 share this name". Under each cover is the artist, then version, album and length. The best match is in front, the next ones right and left of it in turn. The next rings are Other songs, Artists, Albums, Playlists and Videos.
- **Otherwise** the first ring is Best matches (eight, any kind), then one ring for each kind.
- **A tap** opens or plays any cover with a name under it (the front one and its two neighbours). A tap on another cover brings it to the front.
- **Nothing typed:** Last found ("You typed ...", a cross on the one in front), then Your artists, albums, songs, playlists and podcasts. With recent searches cleared, the library rings remain.
- **Voice:** the rings turn by themselves while it listens. The Search key, lyrics, bottom field and suggestion chips are as in the bands.

**What it needs:** as for the bands (picture with each recent search, album and length, rings filled in two steps). The Your ... rings come from what the Library page already loads; signed out they are left out. At most 24 covers in a ring; the Search key's page has the rest.

**Costs and limits:** three names readable at once, against four in the bands; a ring of 16 takes several swipes. Covers use rotation, scale and darkness only, no blur, so Android 11 looks the same. 58 frames a second in a headless desktop browser, with a few long frames while covers load. Only nearby rings are drawn. TalkBack should read each ring as a list. Not tried on a phone.

### Round four: a simple list

**Owner on the rings (3 December):** "use another design, keep it simple. dont overcomplicate, priorotize functionality".

**Design, the simple list:** private page https://claude.ai/artifact/2GNdzf998kQiHx2JzroFc7, copy in `output/search-simple.html` (uncommitted). The same 375-item sample, with the same six songs put first by hand.

- **One list, the same while typing and after.** It updates with each letter. The Search key only puts the keyboard away; so does scrolling the list. There is no separate results page.
- **Best match first**, a little larger, then Songs, Albums, Artists, Playlists, Podcasts and Videos as rows, with See all where there are more.
- **Similar names:** under every song are the artist, the album and the length. The length is never cut off; a long title takes two lines, so "(Live)" and "(Remix)" stay visible.
- **Tap a row** to play or open it; the three dots open its menu. An artist, album or playlist as best match has a Play button. What is playing is pink.
- **The field is at the bottom**, over the mini player, and rides on the keyboard. Above it: suggested searches while typing, the kinds (All ... Lyrics) otherwise. A cross clears the text and goes back to All.
- **Nothing typed:** Recent, with the picture of what was opened, or a magnifier for a search where nothing was opened. A cross on each, and Clear.
- **One kind:** the whole list, with Best match or A to Z. Nothing found under a kind offers Search everything.
- Voice fills the field and shows the results. Lyrics are as in the other rounds.

**What it needs:** mostly a new arrangement of what `CatalogSearchScreen` already has: suggestions, top result, filters, sorting, row menus. New: the field at the bottom, grouping by kind under All, album and length in the row, and the opened item stored with each recent search (older entries and Wi-Fi sync, export and import keep working with the text alone). The list fills in two steps as today: three results with the suggestions, then the full search; keep the old rows dimmed in between so nothing jumps.

**Costs and limits:** no animation to speak of, so nothing to measure on Android 11 beyond a normal list. With the keyboard open the best match and three to four rows are readable. A long artist name can push the album out of the line; the cover and length still differ. Not tried on a phone.

### Round five: a large cover, then the list

**Approved (owner, 3 December):** "magnificient. lock it in". Build this one; the crowd, bands, rings and simple list are dropped. Where this section refers to the simple list or to "Must keep", those points still apply.

**Owner on the simple list (3 December):** "you overdid it, its too simple now".

**Design:** private page https://claude.ai/artifact/WYku2NGYbjNDWsveDGXpJD, copy in `output/search-cover.html` (uncommitted). The same 375-item sample, with the same six songs put first by hand. It keeps the list's way of working and brings back large pictures and colour.

- **While typing:** the best match is a large cover beside its name, artist, album and length. With each letter that changes it, the new cover slides in and the page takes its colour. Two to three rows below are readable.
- **Search key, or scrolling:** the keyboard goes and the same cover grows to the full width of the screen, uncropped, with its name under it, Play, and Start radio or Open. Same page, same order, nothing reloads.
- **Similar names:** "Also called Hello" comes first, with the artist on top, then version, album and length. Then Other songs, and shelves of large covers for albums, artists, playlists, podcasts and videos. See all or a chip shows one kind (songs as rows, the rest as a grid), with Best match or A to Z.
- **Nothing typed:** swipe through the last things you found as large covers, with "You typed ..." and a cross; the page takes the colour of the one in view. Searches where nothing was opened are rows below.
- The field at the bottom, suggestion chips, voice and lyrics are as in the simple list.

**What it needs:** as for the simple list, plus the colour of a cover (Riff already works this out elsewhere) and a large version of the best match's cover, loaded while typing so it is sharp when it grows. Keep the old cover until the new one has loaded.

**Costs and limits:** one cover that moves and grows, no blur, so Android 11 looks the same. With animations off it changes without moving. The full-width cover means the first row under it starts low on the screen; typing shows the rows sooner. Not tried on a phone.

## 11. Home screen widgets: new look

**Owner (4 December):** first "thats for later", then "lets move on to the widgets", and on this design: "Yes, lock them in".

Prototype: https://claude.ai/artifact/RMm4drBkJbrmoNfmmySsFn (copy: `output/widgets.html`). Today's widgets put a blurred, darkened cover behind everything, with a small cover on top. The new ones show the cover whole, flush with the edge, on the colour of the song.

| New | Size | Replaces | What it does |
|---|---|---|---|
| Player | 4x2 | Player | Cover, name, previous, play, next, shuffle, like, progress |
| Speed dial | 4x2 | new | The first eight speed dial songs; a tap plays |
| Bar | 4x1 | Wide | Cover, name, like, play, next; the bar fills with the song's colour as it plays |
| Up next | 4x4 | Large | Player controls and a list that scrolls, like the new queue: the sooner, the larger, with start times; a tap plays |
| Encore | 4x2 and 2x2 | Encore (2x1) | The heap of covers, time today, and time this week on the larger one |
| Cover | 2x3 | Artwork | Whole cover, name, like, play, next, progress |
| Ring | 2x2 | Circle (3x3) | Round cover with the progress around it; previous, play, next |
| Small | 2x1 | Compact | Cover and play |

**What today's have and these do not:** the song's name on Small (the cover leaves no room at 2x1; it should come back when widened), the name and like on Ring, elapsed time and length on Large, and the seven-day bars and most played song on Encore. The owner was told this before approving, so they go.

**Fits Android widgets (`RemoteViews`, Android 11 up), by design and not yet tried:** covers, the heap and the ring are drawn as pictures; the colour comes from the cover; the cover slides on a song change (`ViewFlipper`); Up next is a `ListView` with a service behind it. Progress moves every 10 seconds, as now. Start times are written when the song, the queue or play/pause changes, and hidden while paused. Corners are rounded by the system from Android 12; on Android 11 the picture must carry them. Update size limits apply to the covers sent.

**Placed widgets:** keep the existing receiver classes, so widgets already on a home screen change look in place and do not vanish. Ring and Encore change size, so check what launchers do with the old sizes.

Not drawn: nothing playing yet, signed out, other sizes, Riff+ accent colours. Tested in a desktop browser only, not as real widgets.

## 12. Queue: new look

**Owner (4 December):** "i like what you did with queue. but make sure it has all the current functionalities of queue, like dragging and deletion."

Prototype: https://claude.ai/artifact/Mzobn1CqxLUfoN4Js3pHjt (copy: `output/queue.html`). Look: the sooner a song plays, the larger its cover (156 now playing, then 112, 88, 72, 60), the page in the colour of the song, the time each song starts, and at the bottom the time left and when the queue ends.

**Every current function must stay** (from `InlineQueue.kt`; "shown" means it works in the prototype):

- Drag by the handle (shown), with scrolling at the edges (shown) and the 5 and 6 November fixes: the list does not jump, and the dragged row stays whole on screen.
- Remove by the button, or by swiping left past 70 dp, with Undo (shown).
- Tap a song to play it (shown). Tap the cover to go back to the player; here the arrow at the top left does it, so keep both.
- Like and the song's menu (shown), shuffle, repeat off, all and one, reshuffle, and DJ order in Riff+ (shown; DJ order is faked).
- History: show the songs already played (shown), which today can also be moved and removed.
- "From ..." and the time left (shown). New suggestions for autoplay (shown as "New ones").
- More songs load when the last one is in sight, with "Finding more music" and the end-of-queue text.
- Delete, Alt+Up and Alt+Down on a keyboard; TalkBack's move up, move down and remove; the haptics; large text; reduced motion.

New on top: holding a song anywhere also picks it up, and autoplay songs have their own heading. Long titles get two lines on the first three rows.

Tested in a desktop browser only, with mouse and simulated touch. Not on a phone or in Compose.

## 13. Android 12: the notification player keeps the old cover

**Owner (4 December):** "on android 12, the player in the notification bar doesn't change the art when the song changes."

Not reproduced, cause not known. The owner asked to log it only and to reproduce and fix it while carrying out the plan ("dont test on emulator now, just log it").

Where to start: the notification comes from Media3 1.11.1's own provider (`DefaultMediaNotificationProvider`); a search of the shared code found no cover loader or cover data of Riff's own for the session, so Media3 loads the cover from the song's artwork address. On Android 12 the system's media player reads the cover from the media session as well as from the notification, so check both.

To check: API 31 and 32, with API 30 and 33 or later beside them; next, previous, a song that ends by itself, Automix, downloads and files on the device; screen on and locked; whether the title changes while the cover stays, and whether the cover catches up later.

## 14. Android 12: glass keeps the background of the page before

**Owner (4 December):** "in android 12, the glass doesn't update its background in time, keeping backgrounds of previous pages."

Not reproduced, cause not known; reproduce and fix while carrying out the plan, as item 13.

Where to start: the glass is the Kyant backdrop library, 2.0.1, through `riffGlass`. Find out which glass path Android 12 takes (API 31 and 32 have blur but not the runtime shaders of API 33), and when the picture behind the glass is drawn again after a page change.

To check: API 31 and 32, with 30 and 33 or later beside them; the mini player and tab bar after changing tabs, opening and leaving an album, scrolling, and opening and closing the player; whether the glass stays wrong or only lags; reduced motion and the glass settings. The new pages of items 3 to 10 change the page colour as you scroll, so they rely on this more than today's do: fix it before or together with them.

## 15. Player: new icons for the bottom row, on one line

**Owner (4 December):** "update these icons in the player to look more modern. change the icons of the speaker, headphone, earphone, wireless earphone to be more modern and more desgined. also make sure the sit in a same line, unlike now"

Prototype: https://claude.ai/artifact/16qVHfxnJKVU9bizLgbpSu (copy: `output/player-icons.html`).

**Why they are uneven today:** in `AudioOutputControls.kt` (about lines 213 to 241) each of the three columns is centred by itself in a 62 dp row. The middle one holds the icon and the device name, so its icon is pushed up.

**New layout:** one 44 dp line for the three icons and a separate line under it for the device name, at 14 sp instead of 12, with a wider middle column so fewer names are cut. The row grows from 62 to 72 dp: check short screens.

**New icons:** one family on a 32-unit grid (round 2.2 lines), drawn at 30 dp: lyrics, queue, phone speaker, speaker, headphones, wireless earphones, wired earphones, laptop, TV, casting. **Style: Two-tone (owner, 4 December)**, a white outline with a soft fill (34% of the icon colour); Solid was the other choice. Only the device name is shown; names under all three was an option the owner did not ask for. The shapes are in the page's `const D`, key `I`.

**For the plan:**

- `OutputKind` in `AudioOutputPolicy.kt` has only Phone, Earphones, Headphones and Speaker. Wired and wireless earphones need separate kinds. Android reports "wired headset" (type 3), "wired headphones" (4) and "USB headset" (22), which does not say whether they are earphones or headphones, so today these count as headphones unless the name says otherwise. Decide which icon they get; suggestion: wired earphones for type 3, headphones for 4 and 22, the name winning when it is clear.
- Use the same family in the output menu and `CastPicker.kt`, which use the old icons too.
- Keep: pink when controlling the laptop, the queue icon dimmed then, the name hidden with large text, the TalkBack labels, the haptics.

Tested in a desktop browser only. The output menu in the prototype is a sketch to show the icons, not a redesign.

## Not in 0.46.0: album and playlist pages

**Owner (4 December):** "although i dont wanna change how album, playlists or queue look, i am curious to see what design you come up with". The queue was then approved (item 12). Albums and playlists stay as they are ("album and playlists dont need to change"); their ideas are kept only as a curiosity: https://claude.ai/artifact/AE695yAZjtQmCdoxMiykYh (copy: `output/album-playlist-queue-ideas.html`). Do not plan or build them unless the owner asks.

- **Album:** the cover's own colours run on down through the songs; a longer song is a taller row; the playing row fills with light and can be dragged to seek.
- **Playlist:** the large cover follows the list; a strip with one colour slice per song scrolls through the whole playlist.
