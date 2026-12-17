# Riff for Windows UI revamp: locked designs

## Shell

- **Sidebar:** kept exactly as it is in the app (`NavigationSidebar.kt`, the floating glass card or its collapsed rail). Owner, 7 December 2026: "keep the sidebar as it is".

## Home: locked 7 December 2026 (layout only)

Reference: [06-home.png](06-home.png) ([06-home.html](06-home.html)).

Owner: "Lock Home, but dont mess with the background colors, just the layout."

**What is locked**, the layout, taken from the phone's Home:

- Today's sidebar on the left.
- The large "Home" title at top left. A glass search field (Ctrl K) and the account picture at top right.
- One row of the phone's mood pills (All first, the chosen pill tinted), using YouTube Music's moods.
- **Speed dial** as on the phone: 3×3 square tiles with titles on a dark fade, pins, and page dots under the grid. It sits on the left.
- On the right: **Made from your listening**, three split-cover cards, then **Quick picks** as 12 songs in three columns of four, with Play all. The song playing now sits on a highlighted row with moving bars.
- Below: **Listen again**, a full-width row of covers. The rest of YouTube Music's shelves follow as you scroll.
- No player on Home. The only text is shelf names and song/artist names.

**What is not part of the lock:**

- The mockup's backgrounds: the plum wash and the fading dot grid. The app keeps its own backgrounds and colours: Dark glow, mood tint and Living backdrop, as they are today.
- The rim-lit glass edges are a finish proposal, not locked. Confirm them with the owner before building.

## Player and queue: kept as it is, 7 December 2026

Owner: "do not change the current design. ill keep the current design", then "App's player as is".

The revamp does not redesign the player. The full player (`FullPlayer.kt` overlay, `TurntableStage`, `QueuePanel`, lyrics, DJ order, `SingPanel`, the Theater view in `FullScreenPlayer.kt`) and the player bar stay as they are in the app today. The canvas draft and the 07-player mockups are rejected; build nothing from them.

## Search: locked 7 December 2026 (design A, layout only)

Reference: [08-search-empty.png](08-search-empty.png), [08-search-drop.png](08-search-drop.png), [08-search-results.png](08-search-results.png) ([08-search.html](08-search.html)). Design B (09-search-b) was not chosen.

Owner: "Lock design A".

**What is locked:**

- Home's frame: today's sidebar (no destination highlighted, since Search has no sidebar item), the large "Search" title, the account picture at top right.
- Home's search pill grows into a full-width glass field under the title, with a Lyrics toggle and the Ctrl K hint inside it.
- Empty page: **Recent** (recently opened items, round for artists, square for the rest, each with an ×, and recent searches as pills beside them), **Explore** (three wide cards: New releases, Charts, Moods & genres), **Moods & genres** tiles in rows of eight.
- Typing: the field is focused and suggestions drop under it over the blurred page: search suggestions (typed part dimmed, Enter on the first), quick results (song, album, artist; play on song and album), and a "Find … in lyrics" row (Tab).
- Results: kind pills (All, Songs, Videos, Albums, Artists, Playlists, Podcasts) with Lyrics and sort on the right; a top-result card (Shuffle, Play) beside Songs with durations; shelves such as Albums below, the other kinds as you scroll.

**Not part of the lock:** the mockup's background colours (the app keeps its own), and the rim-lit glass edges (a finish proposal, as for Home).
