# Riff desktop design vision (owner, 16 November 2026)

Built in Phase 4 (R4.1–R4.24); see phase4-status.md.

The owner and Claude went through every part of the desktop app on 15–16 November, one mockup at a time. The owner approved every part below. This document records what was decided, so the app can be built from it.

**Ground rule (owner):** anything not decided here carries over from the phone app (`kyant-phase6`). Wording, chip names, menu items and states come from the phone's code, with "phone" changed to "PC". Where this document names a phone file, read it before building that part.

**Relation to Phase 3:** Steps 1–19 of [the Phase 3 briefs](phase3-briefs/README.md) are done. Steps 20–23 were written for the old layout and are superseded by [the Phase 4 briefs](phase4-briefs/README.md) (16 November), which build this document with Kyant glass and the phone's motion throughout.

**Open questions:**

- **Like button:** star (as on the phone) or heart (as drawn)? Unanswered so far.
- **Table columns:** Library's columns (playlist "Updated", artist "Followed") depend on what YouTube Music sends. Check this before building. Hide a column that has no data.
- **Smart Downloads:** shown in the Downloads table only if desktop has it.
- **Sing in the player's … menu:** the phone lists it there. Desktop has a Sing button on the player bar, so this design leaves it out of the menu.
- **Accent swatches:** use the phone's `AccentPreset` list (Riff+ `Appearance.kt`); only Rose was checked.
- **Placeholder wording:** some text in the mockups was Claude's. Use the phone's strings wherever they exist.

## The look throughout

- **Background:** dark plum, from the owner's reference picture of Home. Glass panels sit over it.
- **Colour pages:** pages about one thing (a playlist, album, artist, the full player, the mini-player) take a colour from its artwork. As on the phone (`ImmersiveCollection.kt:35`, `readableArtworkTone()`), it is darkened enough for white text and fills the page. The Play button's text uses the same colour.
- **Fades:** artwork fades into that colour with no hard edge. On a 16:9 split it fades sideways.
- **Shelves and tiles:** names sit **inside** the artwork, on one line, cut off with "…". Artists get round tiles.
- **Lists of a collection:** tables with sortable column headers (see Library).
- **Pop-ups:** glass. Menus, dialogs, sheets, notices and tooltips share one style.

## 1. The frame

There are only three parts: sidebar, title bar and player bar. There is **no** queue column and no panel that stays open, so pages always get the full width.

### 1.1 Sidebar

- **From the top:**
  1. Search box with the "Ctrl K" hint
  2. Home
  3. Podcasts
  4. Radio
  5. Library
  6. a divider
  7. **Playlists**: every playlist you have, scrolling. The header has Sort and + (New playlist). Each row has a cover, a name and a second line saying what it is.
  8. the account picture with **Settings** at the bottom
- **Playlist row states:**
  - **Playing:** pink name and a speaker icon.
  - **Hover:** a lighter row and "…".
- **Narrow version:** below about 900 px of window width, or when you drag the sidebar's edge in, it shrinks to icons and playlist covers only.
- **Removed from today's sidebar:** Search as its own page link, Discover, Downloads (reach it from Library), Diagnostics (moved to Settings → About) and the shortcut hint card.

### 1.2 Title bar

- **Contents:** the Riff mark on the left, then Back and Forward (dimmed when there's nowhere to go; Alt + arrows and the mouse side buttons also work). The window buttons are on the right.
- **Background:** always a soft **black gradient** across the top that fades into the page, as on the phone. No border, no glass strip and no page name, even when you scroll.
- **Removed:** the "RIFF / HOME" breadcrumb and the "Search music" box.

### 1.3 Player bar

- **Shape:** a floating glass pill along the bottom.
- **Left:** artwork, title, artist and like. Clicking the artwork or title opens the full player.
- **Middle:** previous, play/pause and next above the seek bar.
  - The seek bar has a faint layer showing what has loaded ahead.
  - **While dragging,** the bar thickens and the lyric line at that point floats above the cursor with its time (R3.17).
- **Right, in this order:**
  1. **Volume.** The speaker icon opens upwards on hover or click into a separate floating glass pill **entirely above the bar**, with a gap: a vertical slider with the percentage on top. The mouse wheel works over it. The gap counts as part of the control. It folds away when the pointer leaves.
  2. **Lyrics**
  3. **Repeat** (pink when on)
  4. **Shuffle**
  5. **Sing** (pink when on)
- **Moved off the bar:** queue, Cast and the mini-player. They live in the full player.
- **Failed song:** the line under the title turns pink and gives the reason, and play becomes **Retry** (R3.19). While loading, that line says so.
- **Wi-Fi sync:** see 35.

### 1.4 Queue

- **Only inside the full player** (owner): no panel over pages, no global shortcut. See 18.

### 1.5 Mini-player

- **Window:** separate and always on top. The **pin** turns keep-on-top on or off. Drag it from any empty area; it remembers its size and where it was.
- **Colour:** the artwork colour, like the colour pages.
- **Compact:**
  - artwork, title and artist
  - previous, play/pause, next and like
  - the seek bar with times
  - in the corner, back to the full window and a lyrics button
- **Expanded (lyrics):**
  - the artwork fades into the colour
  - synced lyrics: the current line big, the others fading
  - the controls at the bottom
- **Opening it:** from the full player. "Back" returns there.

### 1.6 Tray

- **Left-click:** opens Riff.
- **Hover:** "Riff · title — artist".
- **Right-click menu, in glass:**
  - the playing song with artwork
  - like, previous, play/pause, next and repeat
  - Open Riff, Mini-player, and Sleep timer (showing time left)
  - Quit Riff, set apart at the bottom

## 2. Pages

### 2.1 Home (7)

Based on the owner's reference picture.

- **Title:** "Home".
- **Category chips:** "All" plus the moods YouTube Music sends, exactly as on the phone (`HomeFeed.kt:76`, `provider.homeMoods`). There is no fixed list.
- **Speed dial:** **one row** of **larger** tiles (about 1.6× the reference), with paging arrows and dots for the rest. Names sit inside the tile on one line.
- **Other shelves** (Covers and remixes, Quick picks, and so on): whatever the phone shows, in its order, with names inside the artwork.
- **Background:** the phone's mood photo behind Home when a mood is picked.

### 2.2 Search (8)

- **While typing** in the sidebar box, a glass panel drops from it:
  - the **top result** with a play button
  - suggestions with the phone's ↖ "put in search box" arrow
  - past searches with a clock icon and ✕ to remove
  - arrow keys and Enter work
  - phone source: `SearchSuggestions.kt` and `SearchHistory.kt`
- **Results page** after Enter:
  - "Results for '…'"
  - filter chips with the names YouTube Music sends (as on the phone)
  - a big **top result** card beside a **Songs** list
  - shelves for Albums, Artists and Playlists

### 2.3 Podcasts and Radio (9, 10)

- **Layout:** one shared layout, as on the phone (`CatalogScreens.kt` around line 284).
- **Podcasts:**
  - subtitle "Shows and episodes for you"
  - chips For you, Tech, True crime, Politics, Science, History, Comedy, Business, Health, Education, Sports
  - ends with the "Find a podcast" link
- **Radio:**
  - subtitle "Live now on YouTube"
  - chips Featured, All, then the categories from `RadioCatalog.kt` (Lofi & chill, Jazz & café, …)
  - a **LIVE** badge on each tile
  - ends with "Find more live stations"
- **Shelves** are as on Home.

### 2.4 Discover (11)

- **Dropped** (owner). The phone has no such page. Moods are Home's chips, charts and new releases come as Home shelves, and the rest is Search.

### 2.5 Library (12)

- **Header:** "Library", the phone's subtitle "Your YouTube Music collection", and a history button.
- **Chips, in the phone's order:** All, Songs, Liked songs, Playlists, Albums, Artists, Podcasts, History.
- **Shortcut row:**
  - **Downloads**: a collage of the four latest covers and a song count
  - **On this PC**: the phone's "On device", renamed (owner approved)
  - the **Encore** card ("What you came back to" and this week's time), beside them in the same row
- **Every tab is a table** (owner), with sortable headers:
  - **Songs, Liked songs, History:** title, artist, album, added, length. Hovering a row puts play on its artwork.
  - **Playlists:** title, by, songs, updated, total length. "New playlist" goes at the end of the chips.
  - **Albums:** title, artist, year, songs, added.
  - **Artists:** round picture, name, songs in library, followed.
  - **Podcasts:** show, publisher, added.
  - **All:** title, a **Type** pill (Song, Playlist, Album, Artist, Podcast), a **By** column that fits each type, and added.

### 2.6 Playlist and album pages (13, 14)

- **Layout:** a 16:9 split. The **left 9 parts** are the square cover at full page height. The **right 7 parts** are the song list.
- **Over the bottom of the cover, as on the phone** (`ImmersiveCollection.kt`):
  - the title (the artist line under it on albums)
  - the details line
  - Shuffle, the white **Play** pill, and Save
  - Download all songs (playlists)
  - the description with "More"
  - the ⋮ menu (Rename and Delete for your own playlists)
- **Colour:** the cover **fades sideways** into the artwork colour, and the song list sits on that colour (owner).
- **Song list:**
  - "Search this playlist" and Sort at the top
  - rows show ★ (liked) or • (playing), artwork, title, artist, length and ⋮
  - albums show track numbers instead of artwork
- **Scrolling:** only the list scrolls. On a window too narrow for both halves, the page stacks like the phone.

### 2.7 Artist page (15)

- **Photo:** fills the **entire top half** of the page (the phone uses half the screen too) and fades into its colour.
- **Over the bottom of the photo:** a big name with the subscriber line under it. Then a button row: Play, Shuffle, Subscribe and Radio. These are **not on the phone's artist page**; the owner kept them.
- **Below, the shelves YouTube Music sends:** Top songs in two columns, Albums, Singles, Videos, then Fans also like (round). Each has "See all".

### 2.8 Downloads (16)

- **Header:** "Downloads", "Kept on this PC · N songs, size", and a ⋮ menu with the phone's options.
- **Chips:** All, Downloaded, Pending (with a count), and "Search downloaded songs".
- **Table:** title, artist, **Status**, size and an action.
- **Status, in the phone's wording:**
  - "Downloading N%" with a pink bar and pause
  - "Paused" with resume
  - "Retry needed" with restart
  - "Ready offline" with a green tick

### 2.9 Import playlist (17)

- **Opens from:** Library → Playlists.
- **Wording:** the phone's (`PlaylistImport.kt` and `PhonePlaylistsScreen.kt`), with "phone" changed to "PC".
- **Steps:**
  1. The explanation of which files work, and a **drop zone** with "Choose file".
  2. Review:
     - the summary ("N found, N to choose, N not found")
     - found songs ticked
     - unsure songs as chips to choose from, plus "Leave out"
     - not-found songs dimmed
     - Cancel and "Save N songs"
  3. The saved line, with Open playlist and Copy to YouTube Music. The copy asks first, because it writes to the account.

## 3. Player

### 3.1 Full player (18)

- **Layout:** the same 9:7 split and colour as playlist pages. The artwork is on the left, fading into the colour. The ⌄ to close is at the top left, under the black gradient.
- **Right side, in the phone's order** (`NowPlaying.kt`, `AudioOutputControls.kt`):
  - title and artist, with like and **…**
  - the current lyric line
  - the seek bar (with the lyric while dragging)
  - shuffle, previous, play/pause, next and repeat
  - volume
  - the output row: "This PC" and **Cast** on the left; lyrics, **queue** and **mini-player** on the right
- **The … menu:**
  - **Playback tools:** Sleep timer (with time left), Playback speed, Equalizer
  - **This song:** Add to playlist ›, View artist, View album, About this song, Share YouTube Music link, Stats for nerds
- **Queue and lyrics replace the controls, not the artwork** (owner). The artwork always stays.
  - **Queue:**
    - the header "Playing from … · N min left" with … (which holds DJ order) and ✕
    - the playing song in pink
    - **Up next** with drag handles, plus "…" and ✕ on hover
    - an **Autoplay** section, dimmed, with **Refresh** (R3.15)
  - **Lyrics:** synced lyrics, the current line big and the others fading, and a translation and romanisation button.
  - **Both** keep a slim strip at the bottom: previous, play/pause, next, a thin seek bar, and the lyrics and queue buttons. ✕ returns to the full controls.

### 3.2 Lyrics (19)

- Covered by 3.1, the mini-player (1.5) and the seek-bar lyric (1.3).

### 3.3 Sing (20)

- **Opens:** as a glass pop-up above the player bar's Sing button.
- **Wording:** the phone's (`SingDialog.kt`, Riff+), with "phone" changed to "PC".
- **States:**
  1. Not prepared: the explanation, **Prepare this song**, and the time and space note.
  2. Preparing: "Separating the vocals… N%", a bar and **Stop**. Closing the panel doesn't stop it.
  3. Ready: "This song is ready to sing along to.", the **Vocals off** switch, and the note that it doesn't play on Cast.
- **Sing-along screen:** the full player's lyrics view.

### 3.4 Visualizer (21)

- **Exactly the phone's Riff+ visualizer** (`Visualizer.kt`).
- **What it shows:** 24 bars above the seek bar in the full player, drawn from Riff's own decoded audio.
- **When:** off by default (turn it on in Settings). It updates at most 30 times a second, only while the full player is on screen, and settles when paused.
- **Reduced motion:** one still picture.

## 4. Your own corners

### 4.1 Encore (22)

- **The idea:** calm, one thing at a time (owner), with the phone's sections and names.
- **Header:**
  - "Encore"
  - a compact Day / Week / Month / Year / All time switch, with arrows to step through periods
  - a **…** holding Save as playlist and Save CSV
- **Top, read downwards:**
  1. One big number: "This week you listened for 6 h 12 min".
  2. One plain summary sentence, which includes the phone's "Listening personality" line.
  3. One quiet line of facts: streak · % new to you · % finished, not skipped.
  4. Side by side:
     - **one** top list with a Songs / Artists / Albums switch, showing five rows
     - **one** chart, Peak hours, labelled in words ("Peak at 22:00") with only the busiest hour bright
- **Further down, full size, reached by scrolling** (owner: not collapsed):
  - **Listening habits:** a 16-week calendar.
  - **On this day:** a shelf.
  - **Forgotten favourites:** a shelf.
  - **Milestones**, beside **Where it played from**, shown as bars.

### 4.2 DJ order and Blend (23)

- **DJ order:**
  - **Where:** the queue's … → DJ order. It replaces the full player's controls, like the queue.
  - **Contents:**
    - the explanation
    - Build up / Steady / Wind down
    - the analysed-songs line
    - a preview with tempo and key, "Stays in place" tags, and unanalysed songs dimmed
    - "Analyse N local songs" and **Apply DJ order**
  - **Wording:** today's desktop (`ui/screens/DjOrderStage.kt`).
- **Blend with a friend:**
  - **Where:** a page reached from Library → Playlists.
  - **Left:** your code image (top songs of the last 365 days) with Save image and Copy.
  - **Right:** a drop zone for your friend's code image.
  - **Note:** the privacy note stays at the bottom. Today's wording is in `ui/screens/BlendStage.kt`.

### 4.3 Account (24)

- **Where:** the account picture in the sidebar, or the Settings account row.
- **Signed in:**
  - a profile card with "YouTube Music account connected" and **Sign out**
  - **Saved accounts** to switch between (as on the phone), each keeping its own library, downloads and Encore, plus "Add another account"
- **Signed out:**
  - one card, **Connect YouTube Music**, saying that sign-in happens on Google's own page in a separate window
  - one button, **Sign in with Google**
- **Phone warnings** (expired session, failed switch, the sign-out confirmation) appear when needed.

### 4.4 Settings (25)

- **Structure:** the phone's, from `SettingsScreen.kt` and `SettingsBento.kt`: glass tiles of mixed sizes, each section in its own colour.
- **Opening page, top to bottom:**
  1. Search settings
  2. **Account:** a full-width row of **moderate thickness** (owner)
  3. **Moods:** a **thin** full-width row showing the mood that's on. It **expands in place** into the mood chips plus "Keep what's set now as a mood", and the tiles move down (owner).
  4. The six section tiles, 3 × 2: **Sound**, **Look & feel**, **Lyrics**, **Downloads & data**, **Library & privacy**, **About**. Add a seventh, **Devices**, for Wi-Fi sync (35).
- **Inside a section:** the phone's settings as a bento of tiles that come in one after another. Look & feel, for example:
  - Glass strength (default 1.5)
  - Frosted (on, frost 10%)
  - Accent colour (the eight presets, Rose by default)
  - Reduce motion
  - Visualizer (off)

### 4.5 Diagnostics (26)

- Restyled to match, and moved into **Settings → About**.

## 5. Pop-ups

All pop-ups are glass, in one style.

- **27, menus:**
  - **The song menu** (right-click or ⋮) holds the phone's song options (`SongActionMenu.kt`), in groups:
    1. Add to queue, **Add to playlist ›** (a submenu with New playlist on top, then playlists with covers), Download song, Pin to speed dial
    2. View artist, View album, View credits, About this song, Your history with this
    3. Share YouTube Music link, Select (or Ctrl+click)
    4. Not interested, then Never play this song / artist in soft red
  - **Context changes the options,** as on the phone: Remove download, Remove from queue, Remove from playlist.
- **28, dialogs:**
  - glass cards over a dark veil
  - Cancel on the left, the main action on the right; a delete button is soft red
  - Enter confirms, Esc cancels
- **29, selection bar:**
  - ticked rows get a pink checkbox and tint
  - a glass bar floats above the player bar with "N selected", Play next, Add to playlist, Download and ✕ (the phone's wording)
- **30, notices:** a glass pill above the player bar, with a pink **Undo** when possible. It fades away after a few seconds.
- **31, tooltips:** the button's name plus its shortcut.
- **32, keyboard shortcuts:** **?** opens a two-group panel, Playback and Moving around. Use the real shortcut list (`app/ShortcutRegistry.kt`). The mockup's combinations were placeholders, except Ctrl+R, F5 and Ctrl+K.
- **33, sheets:**
  - **Sleep timer:** the phone's choices (5, 10, 15, 30, 45, 60, 90 min; end of this song; after 2, 3 or 5 songs; end of queue; Fade out), plus Turn off and Done.
  - **Playback speed:** the desktop's steps, 0.75×, 1×, 1.25×, 1.5× and 2×, plus a slider, the restart note and pitch.
  - **Cast:** "Play on", with This PC first, then speakers on the Wi-Fi.
  - **M4A export:** the song, the AAC warning, a switch you must turn on (the existing "Conversion warning must be accepted" rule), then Choose where to save.

## 6. Shared states (34)

- **Loading:** placeholder shapes in the real page's layout. No full-page spinners.
- **Empty:** an icon, a heading, one line about how to fill the page, and one button.
- **Offline:** says so plainly, with **Go to Downloads** (R3.18).
- **Failed:** what didn't load, and **Retry**. For a signed-out or expired account, the button becomes **Sign in**.

## 7. Wi-Fi sync (35), preliminary

**Preliminary** (owner): the feature isn't built yet, so more may be needed. It follows [the Wi-Fi sync plan](../../../../docs/wifi-sync-and-remote-plan-2026-11-14.md) on the phone checkout.

- **Pairing:**
  - Settings → Devices → Pair a phone shows a **six-digit code** to type on the phone
  - it says both need the same Wi-Fi
  - the code expires after a few minutes
  - there's a Cancel button
- **Settings → Devices:**
  - **Device card:** each paired device with connection and last sync, and **Forget**.
  - **Sync with this phone:** a switch, listing what syncs.
  - **Copy sound settings from this phone:** a one-time copy.
  - **Pair a phone.**
  - **Help:** the plain explanation for Wi-Fi that blocks devices from reaching each other, suggesting the hotspot.
- **Remote control:**
  - while the phone plays, the player bar becomes its remote: "Playing on <phone>" in pink, with the buttons controlling the phone and **Play here** to move playback to the laptop
  - "Play on phone" and "Add to phone's queue" join the song, album and playlist menus
  - the laptop as a lyrics screen is the full player's lyrics view
