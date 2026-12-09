# Riff for Windows redesign v2: locked sections

Rules for every section: [RULES.md](RULES.md). The first attempt (`../revamp-2026-12-07/`) is disregarded.

## Shell (locked with Home, 7 December 2026)

- The phone's floating glass tab bar, standing upright on the left: Home, Podcasts, Radio, Library. The chosen tab is a lighter glass lens with a pink icon.
- Search is its own round glass button under the rail, as on the phone.
- **Player bar: the app's current one, kept as it is** (owner, 7 December 2026: "keep the current iteration of miniplayer"). `desktop/ui/shell/PlayerBar.kt` and `RiffPlayerBarTokens.kt`: a floating liquid-glass card 12 from the window's edges, 72 high, 16 corners, the seek line along its top edge. Left: previous, play/pause, next and the time. Middle: cover, title, artist · album, like, menu. Right: lyrics, output, volume, repeat, shuffle, open the player. Drawn in [bar.js](bar.js).
- Pages scroll under the rail, the Search button and the player bar, with the phone's dark fades at the top and bottom.

## Home: locked 7 December 2026

Owner: "Lock Home". Reference: [01-home-top.png](01-home-top.png), [01-home-scroll.png](01-home-scroll.png), [01-home-mood.png](01-home-mood.png) ([01-home.html](01-home.html)).

- "Home" title, the account picture at the top right, the greeting with the Moods button. A mood replaces the greeting with its name, and the button turns white and reads "Moods ×".
- **Speed dial**, with its heading: one 3×3 page of 128 tiles, 14 apart, titles on a dark fade, pins. Pages scroll vertically, with the page dots in a column beside the grid (owner: the 3×6 version was crowded and had no label).
- **Mixed for you** beside it: three fan cards (three covers fanned on the first cover's colour).
- **Quick picks:** four of the phone's four-row pages side by side, with Play all. The playing song is highlighted with moving bars.
- Then YouTube Music's shelves in the phone's order: Listen again, Forgotten favourites (grey until in view), Albums for you, Music videos for you, and the rest as YouTube sends them.
- With a mood chosen, the speed dial and mixes go away, the page takes the colour of the cover in view, and the mood's own shelves fill the page.
- Backgrounds as the app has them: Dark glow by default, the mood tint while a mood is chosen.

## Search: locked 7 December 2026

Owner: "lock search". Reference: [02-search-empty.png](02-search-empty.png), [02-search-typing.png](02-search-typing.png), [02-search-results.png](02-search-results.png) ([02-search.html](02-search.html)).

YouTube Music's categories live here: its search kinds are the pills, and its Explore pages (Moods & genres, New releases, Charts) fill the page before you type. The phone has no Explore page of its own.

- "Search" title and the account picture. The phone's glass field sits at the top of the page, 960 wide.
- Pills under it, YouTube Music's kinds: All, Songs, Videos, Albums, Artists, Playlists, Podcasts. Then, set apart, **Lyrics in downloads** (the phone's lyrics search: this PC's downloads only, never sent). On All, a pill scrolls to its row.
- **Before typing:** Recent finds with their pictures (artists round) beside Recent searches (each with ×, Clear on the heading); Moods & genres as tiles in the colour of their songs with a tilted cover; New releases; Charts below it (drawn and locked 7 December 2026; see Charts below).
- **While typing:** suggestions drop from the field in the phone's grey pop-out glass, the untyped part in bold, then three quick results (song, artist, album); the page behind is dimmed.
- **Results (All):** the best match as a large card in its cover's colour (Play in pink, Shuffle, More), Songs beside it with lengths and menus, then Artists, Albums, Videos, Playlists and Podcasts.

## Podcasts: locked 7 December 2026

Owner: "Lock Podcasts". Reference: [03-podcasts-top.png](03-podcasts-top.png), [03-podcasts-scroll.png](03-podcasts-scroll.png), [03-podcasts-show.png](03-podcasts-show.png) ([03-podcasts.html](03-podcasts.html)). From the phone's `PodcastPage.kt`, `PodcastStage.kt`, `PodcastFilm.kt`, `PodcastRuler.kt`, `PodcastShelves.kt` and `PodcastShowPage.kt`.

- The phone's podcast ground (`#0C0C0F`) under the front episode's colour. "Podcasts" title, then the genre pills: For you, Tech, True crime, Politics, Science, History, Comedy, Business, Health, Education, Sports.
- **Stage:** the newest episode of each show as wide 16:9 pictures in a loop. The front one is 800 wide, with the show, title, length, age, and a pink bar for how far it was heard. Two on each side turn away, shrink and darken.
- **Film strip** across the full width under it: the episode's own frames, sprocket holes, chapter ticks, a fixed pink needle; dragging it looks inside. Under it: the moment, chapter and time left, then From the start, Watch, and Listen in pink.
- **Carry on:** half-heard episodes, three side by side, with the time left.
- **How long have you got?:** the ruler of minutes (0 to 2 h), a mark for every episode at its real length. Pulled to a time, the episodes that fit stand up in pink and are listed under it.
- **Shows:** covers that turn as they pass; the middle one is named and opens the show. Then topic shelves of wide pictures with lengths, and Find a podcast.
- **A show:** back button, large cover, title, author, two lines about it with More, in the cover's colour. The newest episode large on the left with Listen and Watch. The others on the right, each with a bar as long as the episode against the longest, filled for how much was heard.
- ~~Episodes play through the locked player bar; no separate episode player is drawn in the redesign.~~ Superseded 9 December 2026 (owner: "podcasts and radio should function exactly like how the phone version behaves"): an episode opens the episode player, ported from the phone's `EpisodePlayer.kt`, in the song player's place: Listen / Watch ("Sound only" for a cover with sound), the cover or the moving picture with a full-screen button, title and show, the episode's film as its seek bar with chapter marks, clocks and current chapter, speed / back 15 / play / forward 30 / queue, the chapters as bars, and the words under the episode. The bar still shows while no player is open.

## Radio: locked 7 December 2026 (the building, then the room)

Owner: "why is miniplayer visible even when full player for radio is showing. rest is good lock the rest in". Reference: [04-radio-building.png](04-radio-building.png), [04-radio-scroll.png](04-radio-scroll.png) ([04-radio.html](04-radio.html)). From the phone's `RadioPage.kt`, `RadioBuilding.kt`, `RadioStations.kt` and `RadioCatalog.kt`.

**Locked, the building:**
- **Sky** by the time of day (night, dusk, day in the phone's colours), holding the "Radio" title and how many stations are on air, the sun or moon, and the roof line across the window.
- **Floor pills** in the sky, one per floor, scrolling sideways where they do not fit; a pill jumps to its floor, and the floor at the top of the page is the one that is on.
- **Wall:** fine brick rows, darker at the sides, a ledge between floors. Each floor shows its name and "n on air".
- **Floors** from the top: Your rooms (saved stations, all windows one size), then Lofi & chill, Jazz & café, Classical & piano, Ambient & sleep, Nature & soundscapes, World & lounge, Indian music, Electronic & house, Synthwave, News & talk.
- **Windows,** 8 across: the live picture with a LIVE tag, frame, centre bar and sill; name and channel with listeners under it. The most-listened station has a window of four, left on one floor and right on the next. The playing station has a pink frame. Channels not on air have their curtains drawn.
- **Shop** at street level after the last floor: Find more live stations.

**The room (locked 7 December 2026, owner: "Lock the room"):** [04-radio-room.png](04-radio-room.png). The room is the player for a station, in the player's place, so the player bar is not drawn while it is open (`shell(..., { bar: false })`). Its live picture fills the window and stays still (owner, 9 December 2026: the drift slid it into black at the edges). Since 9 December 2026 (owner) the room is also what the open player shows for any live track, wherever it was started, as the phone's `RadioRoomHost`; from there, room above and below step through the building's stations, Your rooms first, as the phone's room pager. Watch (owner, 9 December 2026: "do the live picture too, fix the native decoder") draws the station's moving live picture, still and full-width, over the cover until its first frame comes, as the phone's Watch. Media Foundation cannot open an endless live stream, so Riff fetches the station's HLS picture (720p at most), keeps only the video, rebases each segment's clocks and opens each finished segment from memory while the one before it plays (`TsVideoOnly`, `LiveSegmentStream`, `rw_video_open_memory`). Listen keeps the still picture. Down arrow (back to the building) and More at the top. At the bottom centre: live dot with listeners and floor, the station, the channel; heart, room above, play/pause, room below, full screen; the Listen / Watch pill; and, since the bar is gone, the phone's output and volume (`AudioOutputControls`): the output device and the player's liquid glass volume slider (`PlayerOutputRow`, also under the episode player's controls).

## Library: locked 7 December 2026

Owner: "Lock Library". Reference: [05-library-field.png](05-library-field.png), [05-library-playlists.png](05-library-playlists.png), [05-library-podcasts.png](05-library-podcasts.png), [05-library-artists.png](05-library-artists.png), [05-library-list.png](05-library-list.png) ([05-library.html](05-library.html)). From the phone's `LibraryPage.kt`, `LibraryShortcuts.kt`, `LibraryItems.kt`, `LibraryField.kt`, `DriftField.kt`, `DriftLayout.kt` and `LibraryList.kt`.

- Dark glow ground. "Library" title; round head buttons: Shuffle all (All, Artists, Liked songs, Songs) or New playlist (Playlists), field / list switch, History, then the account picture.
- **Shortcuts** as raised tiles with counts: Downloads, On this PC, Encore (this week's time).
- **Kind pills** with counts, the phone's `LIBRARY_KINDS`: All, Albums, Artists, Playlists, Liked songs, Songs, Podcasts.
- **Drift field (the default):** the phone's honeycomb filled from the middle and bent like a lens, widened for the window (it reaches further across than down). The front cover has a white edge; a glass caption under it gives its title and line, open and a pink play. Drag, scroll or the arrow keys move it; Enter plays.
- **Every kind is in the field** (owner: "all categories should all appear in drift field"). On All they mix, each in its own shape: albums square, artists round, playlists with a stack behind, songs with a note, podcasts with rounder corners and a microphone. Large covers carry a kind badge (28 icon on a 46 chip, label on the largest; owner: "bigger"). Liked songs (pink, heart) and Downloaded (blue, arrow) are tiles of their own beside the middle, without badges. A kind pill fills the field with that kind alone, without badges.
- **List view** (from the switch): search box, A to Z, count; Liked songs, Downloaded and On this PC cards; rows of 74 with 58 covers in two columns, play and more, the playing one pink with bars, pins; an A–Z rail at the right edge.

## Album page: locked 7 December 2026

Owner: "Lock the album page". Reference: [06-album-top.png](06-album-top.png), [06-album-scroll.png](06-album-scroll.png), [06-album-menu.png](06-album-menu.png) ([06-album.html](06-album.html)). From the phone's `ImmersiveCollection.kt`, `CollectionTools.kt` and `RecordDetails.kt`.

- The page takes the cover's own colour. The **cover** stands on the left, the window's full height (900 wide), and fades into that colour on its right and lower edges; it stays put while the songs scroll.
- **Back** at the window's left edge, above the rail (owner: not in the middle); the collection's menu at the cover's top right.
- Over the cover's foot, centred as on the phone: title (56), artist (26, opens the artist), "Album · year", "n songs · length". Under them the phone's buttons: Shuffle (round), Play (wide white pill, written in the cover's colour), Save (+).
- **Right:** the description, three lines with More; Download all songs; the search ("Search this album") and the sort chip (Album order); the numbered songs with plays, length and menu, the playing one pink with bars, liked ones with ★.
- **Further down:** release date, length and label; then YouTube Music's album shelves: More by the artist (See all) and Other versions.
- **A song's menu:** the phone's grey pop-out glass: Download song, Add to playlist, Add to queue, Start radio, then Go to artist, Send to phone, History in Encore.
- The rail keeps the section the album was opened from lit.

## Playlist page: locked 7 December 2026

Owner: "Lock playlist page". Reference: [07-playlist-top.png](07-playlist-top.png), [07-playlist-sort.png](07-playlist-sort.png), [07-playlist-menu.png](07-playlist-menu.png) ([07-playlist.html](07-playlist.html)). The phone's `ImmersiveCollectionDetail` with `playlist = true`, so the locked album page's layout with these differences:

- **Cover:** the playlist's picture; for the account's own playlists a 2×2 of song covers. The page takes its colour. Lines: the owner ("You"), "Playlist · Private · year", "n songs · length". Shuffle, Play, Save as on the album.
- **Rows** (64 high): the song's own 48 cover, title, "artist · plays", no numbers; on the desktop the columns Album, Added and Time with headings; length and menu. The playing song is pink with bars over its cover.
- **Search and sort:** "Search this playlist" and the chip in the phone's sort (Manual ordering by default). The sort menu: Top voted (greyed with "Voting not available for this playlist" when YouTube gives no votes), Manual ordering, Newest first, Oldest first, Title, Artist, Album; the chosen one ticked in pink; Newest and Oldest greyed when no dates are supplied.
- **The playlist's menu** (cover top right): Send to phone; then, for a playlist the account can edit, Rename playlist and Delete playlist (red). Never for Liked songs or Episodes for later.
- **A song's menu** adds Remove from playlist on an editable playlist (YouTube adds a removed song back at the end on undo, as the phone says).
- A YouTube Music playlist (Supermix and the like) keeps YouTube's cover and has no Rename or Delete.

## Artist page: locked 7 December 2026

Owner: "Lock artist page". Reference: [08-artist-top.png](08-artist-top.png), [08-artist-turned.png](08-artist-turned.png), [08-artist-scroll.png](08-artist-scroll.png) ([08-artist.html](08-artist.html)). From the phone's `ArtistPage.kt`, `ArtistSongs.kt`, `RecordShelf.kt` and `RecordDetails.kt`. Whatever YouTube leaves out is left out.

- **Hero:** the artist's picture across the full width (450 high), fading into the page in its colour. Over it: the name (92), the audience line, then Play (white pill), Shuffle (round) and Radio (pill). Back at the window's left edge, as on the album page.
- **Top songs** (left, 860 wide): five rows of 72, each on its cover's colours with a lighter bar as long as its plays beside the most played; title, E mark where explicit, album; the count on the right with "Most played" or "plays". The playing song has pink bars over its cover. See all.
- **Records** (right): Albums / Singles & EPs chips; the phone's shelf: the front record's sleeve with its disc out above it, the others turned away beside it, the front one's colours washed behind. Under it its title and line ("Album · 2025 · 11 songs · 42 min"), Songs and Play. Drag or arrow keys move it; clicking the front one **turns it over** to its first eight songs with play bars, "Most played: …", close and "All n songs"; the others fade while it is turned.
- **Once the picture has gone:** a bar in the page's colour takes the name over, with Play at the right.
- **On screen:** Videos / Live shows chips; the first video large (with its title, views and a play button), the next four in a 2×2 beside it, each with its length.
- YouTube's other shelves for the artist (Featured on, playlists and the like) follow as cover shelves.
- **Fans also like** (round, 150) beside **About** (three lines, views, More).

## Settings: locked 7 December 2026

Owner: "Lock Settings" (after "reduce deadspace"). Reference: [09-settings-sound.png](09-settings-sound.png), [09-settings-playback.png](09-settings-playback.png), [09-settings-search.png](09-settings-search.png) ([09-settings.html](09-settings.html)). From the phone's `SettingsScreen.kt`, `SettingsBento.kt`, `SettingsSound.kt` and `SettingsMoods.kt`. Opened from the account picture; no rail tab is lit.

- **Left, the phone's opening page (600 wide):** "Settings"; the account card (Manage account); **Quick** switches, solid pink while on: Automix (Blend on Riff), Boost, Saver, At sign-in (start with Windows, in place of the phone's Haptics); "Search settings"; the **Moods** tile in lavender with the mood that is on; the eight section tiles in two columns, each in its colour with what is set inside: Sound, Playback, Devices, Look & feel, Lyrics, Downloads & data, Library & privacy, About; the version and build line.
- **Right, every section on one continuous page** (owner: no dead space): each section's icon and heading, then its glass tiles three across. A section tile on the left jumps to its section and is outlined while that section is at the top.
- **Tiles:** a switch is one row (icon badge, name, help, switch), its edge pink while on; a link has its value and an arrow; a slider has its value and ticks. Large tiles only where the phone has them: the Volume booster with its dial (two rows high), the Equalizer with its bands, Blend between songs with Crossfade / Smart / Automix and the picture of two songs meeting. Tiles fill every row.
- **Sound:** Volume booster, Equalizer, Normalize volume, Boost level. **Playback:** Blend between songs, Get downloads ready while idle, Pause when muted, Skip silence at the end of songs, Skip all silence. **Devices:** Wi-Fi sync, Bluetooth resume. **Look & feel:** Glass intensity, Frosted glass, Calm transitions, Reduce motion, High-contrast controls. The other sections follow the phone's in the same way.
- **Search:** matching sections stay lit with the matching setting named and the word marked in pink; everything else falls back, as on the phone.

## Full player: locked 7 December 2026

Owner: "Lock the full player" (after "keep the current layout, but improve upon it", "the current layout has the cover art taking left half of the screen while the controls and the vinyl takes the right half. tweak that" and "make the lyrics bigger and make the player more spaced out from top to bottom"). Reference: [10-player-player.png](10-player-player.png), [10-player-lyrics.png](10-player-lyrics.png), [10-player-queue.png](10-player-queue.png), [10-player-menu.png](10-player-menu.png) ([10-player.html](10-player.html)). It is the app's current split (`desktop/.../ui/screens/FullPlayer.kt`, `Turntable.kt`, `PlayerPanels.kt`) with the phone's controls (`NowPlaying.kt`), tweaked. It opens in the player bar's place, so the bar is not drawn while it is open; the rail and Search button stay.

- **Split, half and half (960 | 960):** the cover fills the left half, the window's full height, and fades into the player on its right. The right half sits on the living backdrop: the cover's right edge, stretched, blurred and drifting. Close ⌄ at the top left (window edge), mini-player at the top right.
- **The record (top of the right half):** the app's turntable, its label the cover, grooves, a tonearm whose needle shows how far the song has played, glossy rings where each part begins, each tagged (Verse, Chorus, Bridge), the part playing lit white.
- **The controls (the phone's column, 600 wide, spread down to about 60 from the bottom):** the format line (Opus · 48.0 kHz · 160 kbps · Stereo); title 30 and artist with the like star and More; the lyric line (22), swept word by word, › to the lyrics; the seek line with times and "High quality"; shuffle, previous, play/pause, next, repeat (on = white with a dot); volume; the phone's three cells, now labelled: Lyrics, the output (This PC · Speakers), Queue; **Up next**: the next song's cover, name, artist and start time, opening the queue.
- **Lyrics (in the right half, in the record's and controls' place):** headed by the song and artist, with one glass group: source (Automatic), Translate, timing (+0.2 s), Share. Lines 40, the line sung 48 (owner, 9 December 2026: "reduce lyrics size by 20%", from 50 and 60), lit exactly as on the phone (owner, 9 December 2026): the line lights and grows a little from its start, each letter pops up as the sweep reaches it and stays up, a held word grows, shimmers and glows pink (`LyricsKaraoke.kt`, as `app/.../LyricsKaraoke.kt`); other lines dimmer the further they are from it; three dots for an instrumental gap.
- **Queue (same place):** "Up next" with where it plays from and how long; one glass group: Played, Shuffle again, Repeat. The sooner a song plays the larger its cover (80 down to 48), titles aligned; each row has its start time and "in N min", a drag handle, and remove on hover. **Autoplay** below with "Songs like this, after the album" and New batch.
- **A slim glass strip** stays at the bottom while lyrics or the queue are open: previous, pause, next, the seek line with times, and the lyrics / queue switches.
- **More menu:** the phone's grey pop-out glass, opening to the left of More: About this song, Add to playlist, Sounds like this (Riff+), Share song; View album, View artist; Playback tools, Stats for nerds, Pin to speed dial, Never play this song; Download, Continue on phone, History in Encore. **Playback tools** opens its own pop-out further left: Sleep timer, Playback speed, Sing, Sound effects (Riff+), Equalizer, each with its value.

## Charts: locked 7 December 2026

Owner: "Lock both". Reference: [02-search-charts.png](02-search-charts.png), [11-charts-top.png](11-charts-top.png), [11-charts-scroll.png](11-charts-scroll.png), [11-charts-country.png](11-charts-country.png) ([11-charts.html](11-charts.html); the shelf is the `charts` state of [02-search.html](02-search.html), its other states unchanged). YouTube Music's Explore → Charts; the phone has no Explore page, so its list, shelf and pop-out rules carry over.

- **On Search,** under New releases: **Charts** with a country pill (India) and See all; three short lists side by side: Top songs (this week), Trending (rising fastest), Top artists (by listeners, round). Each row: rank, its move this week (up in Mint #5DCAA5, down in Coral #F0997B, "–" unchanged, NEW in pink), the cover, title and artist.
- **The Charts page (See all):** back at the window's edge; "Charts" with the country pill; "This week · updated Thursday 3 December"; pills that jump: Top songs, Top music videos, Top artists, Trending.
- **Top songs:** Play all; number 1 as a card in its cover's colour (as Search's best match): the large 1, "4th week at number one", the cover, title, artist, plays, Play (pink) and More. Numbers 2–15 in two columns beside it, rows 64 with rank, move, 48 cover (play on hover), title, artist and plays.
- **Top music videos:** 16:9 pictures (330 wide) with the rank large on the picture and the length. **Top artists:** round 160 covers, a large faint rank behind each, listeners and the move. **Trending:** rows in two columns.
- **Country menu:** the phone's grey pop-out glass under the pill: "Find a country", Global, then the countries A–Z, the chosen one ticked in pink.

## Encore: locked 7 December 2026

Owner: "start, and you can import encore directly from phone, just scale everything accordingly", then "Lock both". Reference: [12-encore-top.png](12-encore-top.png), [12-encore-close.png](12-encore-close.png), [12-encore-middle.png](12-encore-middle.png), [12-encore-facts.png](12-encore-facts.png), [12-encore-list.png](12-encore-list.png), [12-encore-end.png](12-encore-end.png) ([12-encore.html](12-encore.html)). The phone's 0.46.0 Encore (`EncoreScreen.kt` and its parts, `docs/prototypes/0.46.0/encore-heap.html`): every part in the phone's order and look, about 1.3× its size. The page takes the colour of its top covers, darkening downwards, with the phone's light at the top. Opened from Library; back at the window's edge.

- **Head, beside the heap (the window is wide):** "Encore", "What you came back to", settings, the story ring (the top cover in a pink–amber ring); Day / Week / Month / Year / All time; the period with its steps and its time, numbers large and units small ("11 h 42 m"); the kinds as chips (songs, albums, artists); "212 plays, 2 h 05 m more than the week before" (more in #8FF0B4); the goal bar (pink to amber).
- **The heap:** every album of the period lying on one floor across the page, each as large as the time spent with it, turned a little, kept low under the head; a tap brings one up close, a drag picks one up.
- **Up close:** the page dims; the cover large, its name, artist and place, then time, plays, songs and first day; Play, Open album, History.
- **Under the heap, two or three across:** the biggest day (the days as covers, the chosen one large, bars under them, the day in pink) beside the hour (the 24-hour clock on its blue card, the hour in pink, its cover in the middle); "Only you did this", three fact cards side by side, each with a stage that acts out the words; top albums (1–3 as a poster, numerals behind the covers, then rows with time and "new this week"; By minutes; See all) beside Every day (a month, each day's cover as large as its listening); "You used to love these" (grey covers, the middle one in colour) beside the coins (gold, silver, copper, with the day each was reached); the next coin filling in pink; "Now play it back", the top songs fanned, Play your top 25 and Save as a playlist.

## Downloads: locked 7 December 2026

Owner: "do the same with downloads, keep the layout of downloads same, just tweak it", then "disregard earlier prompt, dont have to keep the current layout", then "Lock Downloads". Reference: [13-downloads-songs.png](13-downloads-songs.png), [13-downloads-albums.png](13-downloads-albums.png), [13-downloads-menu.png](13-downloads-menu.png), [13-downloads-undo.png](13-downloads-undo.png), [13-downloads-empty.png](13-downloads-empty.png) ([13-downloads.html](13-downloads.html)). Replaces the current `DownloadsStage.kt` layout. Downloads is a collection of the user's own, so it is drawn as the album / playlist page; opened from Library; back at the window's edge, More at the picture's top right.

- **Left (900 wide):** a 3×3 of downloaded covers fading into an offline teal (#0f2a2a). Over the picture's foot, centred: a mint download badge, "Downloads" (56), "On this PC", "27 songs · 3 albums · 2 playlists · 1 episode", "1 h 44 min · 233 MB"; Shuffle (round), Play (wide white pill), Change folder (round); under them the folder (D:\Music\Riff) with a small mint free-room bar ("41.2 GB free").
- **Arriving (right, top):** a glass card (28 corners) for what is still downloading: "Arriving", "4 songs · about 30 s on Wi-Fi", Pause all. Rows 60: a round cover inside a progress ring (pink downloading, grey paused, coral failed), title and artist, the phone's status word with "3.1 of 5.0 MB · 8 s" under it, the row's own action (pause, resume, retry) and the menu. The card folds away when nothing is arriving.
- **Kind pills, YouTube Music's download kinds, with counts:** Songs, Albums, Playlists, Episodes. Then the playlist page's search ("Search downloads") and sort chip ("Recently downloaded").
- **Songs:** as the playlist page lists them, under Title, Album, Size, Downloaded headings; a mint tick before the artist; the playing one pink with bars.
- **Albums and playlists:** covers four across, "All here" (mint tick) or "Downloading" (pink) with a bar along the cover's foot; "7 of 10 here" under the name.
- **Song menu:** the phone's grey pop-out glass: Play next, Add to queue, Add to playlist; Go to album, Go to artist, Show in folder; Remove download (red). A removal shows an Undo toast over the list, above the player bar.
- **Empty:** the picture is left blank with the badge, titles and drive (with Change); on the right "Nothing downloaded yet", Browse Home, and three hints (a song, an album or playlist, the folder).

## On this PC: locked 7 December 2026

Owner: "On this PC", then "Lock On this PC". Reference: [14-this-pc-songs.png](14-this-pc-songs.png), [14-this-pc-albums.png](14-this-pc-albums.png), [14-this-pc-menu.png](14-this-pc-menu.png), [14-this-pc-empty.png](14-this-pc-empty.png) ([14-this-pc.html](14-this-pc.html)). Replaces Library's Songs tab (`LibraryStage.kt`: Add music folder, List / Table / Drift, the songs) with a page of its own, opened from Library's On this PC tile; back at the window's edge; dark glow ground; full width, since a local library can be thousands of songs.

- **Head:** "On this PC", "1,284 songs · 96 albums · 212 artists · 38.6 GB in 3 folders"; the List / Table / Drift switch (Songs only); Shuffle (round) and Play (white pill) for the whole library; the account picture.
- **Folders:** a card per watched folder (330 × 112, 22 corners): mint folder icon, path, songs and size, menu, and its state: Watching (mint dot), Scanning with "412 of 640 files read", "182 new so far" and a pink bar along its foot, or "Can't reach the drive · Plug it in" (coral, drive icon). Then a dashed "Add music folder" card ("or drop one anywhere here"); a folder can be dropped anywhere on the page.
- **Pills with counts:** Songs, Albums, Artists, Playlists on this PC; "Search this PC" and the sort chip at the right.
- **Songs (Table):** rows 60 with a 44 cover (play on hover; the playing one pink with bars): title and artist, Album, Quality (a badge: FLAC 24/96, MP3 320, ALAC, WAV …; lossless in mint), Year, Plays, Time, menu; an A–Z rail at the right edge.
- **Albums:** seven covers across with the quality badge on the cover, title, artist · year.
- **Song menu:** the phone's grey pop-out glass: Play next, Add to queue, Add to playlist; Go to album, Go to artist; Show in Explorer, Edit song details, File details ("MP3 · 320 kbps · 7.9 MB"); Hide from Riff (red).
- **No folders yet:** a large dashed drop zone: mint folder, "Bring your own music", "Pick a folder of songs on this PC, or drop one here. Riff keeps watching it, so new songs turn up on their own.", Add music folder and "Use my Music folder", then the formats (MP3, AAC, FLAC, ALAC, WAV, OGG and Opus).

## History: locked 7 December 2026

Owner: "History", then "Lock History". Reference: [15-history-list.png](15-history-list.png), [15-history-pc.png](15-history-pc.png), [15-history-search.png](15-history-search.png), [15-history-clear.png](15-history-clear.png) ([15-history.html](15-history.html)). Replaces `SelectionHistoryStage.kt` (the bare list behind "Back to Encore"); drawn on the phone's History (`LibraryHistoryScreens.kt`). Opened from Library's round History button and Encore's up close; back at the window's edge; dark glow ground; full width.

- **Head:** "History"; a mint lock with "2,418 plays kept on this PC only · never sent anywhere" (On this PC: "84 plays of songs on this PC, kept on this PC only"); the phone's chips YouTube Music / On this PC, each with its own plays; "Search your history" and Clear at the right.
- **The last 14 days:** a strip across the width; each day its top cover, a bar for its listening time, the day and the time ("2 h 10"); today lit (pink bar and name); a day with nothing is an empty tile and "—"; a day jumps to its plays.
- **The plays:** newest first, grouped by day: "Today", "Monday 7 December · 38 plays · 2 h 10 m", Play this day at the right. Rows 60: time, 44 cover (play on hover), title (with "×3" when played again in a row) and artist, where it came from with its icon (Album · Coastline, Radio · Kito Mae, Playlist …, Automix …, Search, Moved from your phone; on this PC the folder and album, "D:\Music · Blue Hour Tapes"), length, menu. Show older plays at the foot.
- **Search:** "4 plays match “lantern”", the matches grouped by day, the matched text underlined in pink.
- **Clear:** the phone's frosted dialog: "Clear YouTube Music history?", that only what Riff kept on this PC goes (YouTube's own history and this PC's plays stay; Encore counts from what is left); a range: the last hour, today, the last 7 days, all n plays; Cancel and Clear (pink).

## Video player: locked 7 December 2026

Owner: "Video player", then "Lock video player". Reference: [16-video-watch.png](16-video-watch.png), [16-video-lyrics.png](16-video-lyrics.png), [16-video-theater.png](16-video-theater.png), [16-video-clean.png](16-video-clean.png), [16-video-settings.png](16-video-settings.png) ([16-video.html](16-video.html)). One player at two sizes. The Theater keeps `FullScreenPlayer.kt`'s behaviour (controls fade after three seconds; Space, Left / Right 15 s / 30 s, Escape; the chapter timeline with the storyboard picture; the Theater sheet); Watch is new and opens when a video plays. Black ground; no rail or player bar.

- **Top, both sizes:** close (chevron down) at the window's left edge; YouTube Music's **Song | Video** switch, centred, in glass; the mini player at the right edge. Theater adds the title and "artist · album" beside close.
- **Watch:** the video 1300 × 731 (24 corners) from the left edge. Under it the pink timeline (buffered in grey, chapter ticks, white knob); Previous, Play (white round), Next, "2:01 / 4:21", the chapter ("Verse ›"), volume; at the right Lyrics, Captions, the quality ("1080p"), settings, Theater, Full screen. Then the title (30), "**Kito Mae** · 120M views · 2026 · Night Signals", and like (with its count), Save, Download, Share, More.
- **The panel (right, 28 corners):** Up next / Lyrics / Related. Up next: "Playing from Kito Mae Radio" and Autoplay (pink switch); videos as 16:9 pictures with the length, songs as square covers with the length after the artist, each marked VIDEO or SONG; the playing one pink. Lyrics: synced lines, the current one large and white, the past dimmer, "Lyrics from the song · synced".
- **Theater:** the window is the picture; the same controls across the full width over a top and bottom shade; over the timeline, the storyboard picture (256 × 144, white edge) with the time and chapter ("2:20 · Chorus").
- **Theater, controls faded:** the picture alone with a thin pink progress line at the foot; with Captions on Lyrics, the line as a caption, sung words white and the rest grey.
- **Theater sheet (the gear):** grey pop-out glass at the bottom right: Video quality (Auto · "1080p now", 1440p, 1080p ✓, 720p, 480p, Sound only · "no picture, less data"); Playback speed (0.75× – 1.5×); Captions (Off, Lyrics, English (auto)); Sleep timer (Off, 15 min, 30 min, End of video).

## Mood and genre pages: locked 7 December 2026

Owner: "mood and genre", then "Lock mood and genre". Reference: [17-mood-mood.png](17-mood-mood.png), [17-mood-scroll.png](17-mood-scroll.png), [17-mood-genre.png](17-mood-genre.png) ([17-mood.html](17-mood.html)). What a tile of Search's Moods & genres opens (YouTube Music's mood / genre pages); replaces the generic browse page (`CatalogBrowserStage.kt`) for them. Home's Moods button still filters Home itself. Back at the window's edge; Search lit in the rail.

- **Ground:** the tile's colour (Chill #1f5a63, Hip-hop #6b4f1c), lighter at the top right, darkening down the page.
- **Head:** "MOOD" or "GENRE"; the name very large (96, weight 800); one line about it; **Play a Chill mix** (a radio of the mood; white pill with the radio icon) and Shuffle (round). At the top right the tile's tilted cover grown into a fan of three (230, turned −10°, 3°, 14°).
- **Pills:** All, then the sub-kinds YouTube sends (Chill: Lo-fi, Acoustic, Jazz, Ambient, Indie, R&B, Classical; Hip-hop: Boom bap, Trap, Conscious, Lo-fi beats, UK rap, Desi hip-hop, Drill).
- **A mood's shelves:** Featured playlists (230 covers, a white play button on hover); Songs for the mood in three columns with Play all; Community playlists (maker and saves); New in Chill (albums, EPs, singles); Chill around the world.
- **A genre's shelves:** Essential hip-hop; **Through the decades** (wide tiles 330 × 160, the decade large over a darkened cover, a line above it: "Where it started", "The golden years" …); Artists to know (round).

## See all pages: locked 7 December 2026

Owner: "see all pages", then "lock in". Reference: [18-see-all-albums.png](18-see-all-albums.png), [18-see-all-songs.png](18-see-all-songs.png), [18-see-all-videos.png](18-see-all-videos.png), [18-see-all-artist.png](18-see-all-artist.png) ([18-see-all.html](18-see-all.html)). What a shelf's "See all" opens anywhere (Home, Search, mood and genre pages, album and artist pages); replaces the generic catalog list (`CatalogBrowserStage.kt`). The artist records wall (T6.3, Drift / Posters) stays, as views of the artist page below. Dark glow ground; back at the window's edge; the rail lit for where it came from.

- **Head:** the shelf's name as the title (44); "From **Home** · 42 albums" (the source, the count, for songs the length too); at the right the sort chip (Recommended, Newest first …) and the account picture. More loads as the page scrolls (a small pink spinner, "Loading more").
- **Albums and playlists:** covers seven across (14 corners), a white play button on hover, the name and "Album · artist" (Single, EP …).
- **Songs:** two columns of numbered rows 64: cover (play on hover), title and artist, album, length, menu; Shuffle (glass) and Play all (white) in the head.
- **Videos:** 16:9 pictures five across with the length on the picture; under each the artist's round picture, the title (two lines at most) and "artist · views".
- **An artist's records:** "Kito Mae", "Albums, singles and EPs · 10 records"; pills All / Albums / Singles & EPs with counts; newest first under year dividers (the year large, a rule, "3 records"); the Grid / Posters / Drift switch beside the sort.

## Wi-Fi sync: locked 7 December 2026

Owner: "wifi sync", then (asked whether it also lives in the player) "Yes, add them", then "Lock Wi-Fi sync". Reference: [19-wifi-sync-page.png](19-wifi-sync-page.png), [19-wifi-sync-pair.png](19-wifi-sync-pair.png), [19-wifi-sync-sheet.png](19-wifi-sync-sheet.png), [19-wifi-sync-remote.png](19-wifi-sync-remote.png) ([19-wifi-sync.html](19-wifi-sync.html)); in the full player [10-player-phone.png](10-player-phone.png), [10-player-phone-queue.png](10-player-phone-queue.png), [10-player-devices.png](10-player-devices.png), [10-player-handoff.png](10-player-handoff.png), [10-player-phone-lyrics.png](10-player-phone-lyrics.png) ([10-player.html](10-player.html), new states only; the locked full player is unchanged). Replaces `WifiSyncStage.kt` (Settings → Devices) and keeps its wording; the player parts follow `FullPlayer.kt`, `RemotePhonePlayer.kt` and the device sheet chosen on 24 November (option A).

- **Page:** "Wi-Fi sync" and "Your phone and this PC keep your library, history and what's playing in step, over your own Wi-Fi. Nothing leaves your network."; the **Sync over Wi-Fi** switch at the top right.
- **The pair:** Riff PC and Mira's phone joined by a dotted mint arc, "Same Wi-Fi · Home-5G"; "Online now · synced 2 min ago"; Sync now, Copy settings, Control the phone, Forget (red).
- **Side:** Pair another phone (small QR, Pair a phone); Connection (network, this PC's address · Show all, Diagnostics).
- **What stays in step:** liked songs and library, listening history, Encore, the downloads list, what's playing (Live), each with its last sync and a switch.
- **When the phone plays here:** open the player or the lyrics screen; "Resume when the output comes back" (the same device, within ten minutes, after Riff paused it); the one-time Copy settings (Background, Equalizer, Crossfade, Automix; they do not stay synced).
- **Pairing:** a frosted dialog: large QR, the 8-digit code ("4829 1736"), the time left with a pink bar, the phone asking with Allow, New code and Cancel.
- **Device sheet (player bar's output button and the full player's output cell):** Control This PC | Mira's phone; "Slide to move the music to Mira's phone"; Project lyrics (to the phone); Play on: the PC's outputs, Bluetooth, Cast.
- **This PC as the phone's remote:** the player bar gets a pink edge, "Playing on Mira's phone", transport, the phone's volume and Play here instead. In the full player: the phone's song, "Playing on Mira's phone · time" above the title, Phone volume, the output cell pink with the phone's name, Up next from the phone, a "Controlling Mira's phone · Play here instead" pill beside close; the queue becomes "Up next on Mira's phone" (changes go to the phone).
- **More menu:** "Continue on <phone>" for each connected phone.
- **The phone's lyrics on this PC:** the lyrics view follows the phone's song, marked "From Mira's phone", with "Back to <this PC's song>"; the strip says what still plays here.
