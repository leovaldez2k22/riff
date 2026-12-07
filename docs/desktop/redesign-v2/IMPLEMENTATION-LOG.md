# Riff for Windows redesign v2: implementation log

Branch: `desktop/redesign-v2-impl` (cut from `desktop/0.50.0` at `b20018ec`).
Owner decisions G1–G8: defaults accepted (7 December 2026).

### T0.1 Mockup render verification (2026-12-07)
Rendered all 77 locked mockup states with headless Edge (`--headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 --window-size=1920,1080 --virtual-time-budget=3000`) into `artifacts/desktop/redesign-v2/mock/` and compared against the committed PNGs in `docs/desktop/redesign-v2/`:
- 77 / 77 identical dimensions (1920 × 1080)
- 76 / 77 pixel-for-pixel identical (MAD = 0.0000, max channel diff = 0)
- 1 / 77 (`10-player-queue.png`) effectively identical (MAD = 0.0000, max channel diff = 3 from backdrop blur rounding)
### T0.2 Baseline gallery and comparison (2026-12-07)
Built `RedesignGallery`, `RedesignFixtures` (deterministic procedural covers ingested into `ArtworkRepository` with RAM URL aliases), `OffscreenGallery` `"redesign-v2"` dispatch, and `scripts/desktop/redesign/compare.py`.
Rendered today's Home (`01-home-top.png`, `01-home-top@1280.png`, `01-home-top@800.png`) and ran `compare.py`:
- `01-home-top`: `edge_mad = 9.7428` (`-side.png`, `-blend.png`, `-edges.png` verified).
- Expected baseline gaps confirmed: two-row title bar pushing page down ~120 px; wide floating sidebar instead of centred 76 px rail + 76 px round Search button; content left inset ~272 px vs 140 px; Home header chips/greeting/size; single-row Speed dial without 3×3 vertical-paged grid or Mixed for you fan cards beside it; Quick picks 2 columns instead of 4; Satoshi/Inter instead of SF Pro Display; brighter `GlowAlpha` backdrop. Player bar already aligns closely at the bottom.
### T1.8 Track 1 shell check (2026-12-07)
Rendered `00-kit.png` and `01-home-top` (`1920×1080`, `@1280`, `@800`) and inspected `-side.png`, `-blend.png`, `-edges.png`:
- Floating glass `RiffRail` (`24, 346, 76×288`) and `RiffSearchButton` (`24, 658, 76×76`) align within 0–1 px of `01-home-top.png` (overlapping white edges).
- Transparent 32 dp title strip (`TitleBar`, G2) sits cleanly at top-right (`3 × 46 = 138 dp`), with pages starting at y = 0.
- Dark glow ground (`ambientPalettes[0]` `#271044 / #123653 / #742A69` with `0.74 / 0.42 / 0.62 / 0.58 / 0.36` alphas and 53% vertical stop) matches `shell.css #ground::before`.
- Unchanged `PlayerBar` aligns at bottom; responsive `@1280` and `@800` (with 8 dp compact rail-to-Search gap below 640 dp height) show zero overlap or clipping.
- Remaining interior differences in `01-home-top` (`edge_mad = 9.6017`) are the legacy `HomeStage`, replaced next in T2.1.

---

## 1. Progress

| Task | Title | State | Commit | Date |
|---|---|---|---|---|
| T0.1 | Branch, log, and mockup render check | Done | `6cb65838` | 2026-12-07 |
| T0.2 | Redesign gallery, fixtures, and comparison script | Done | `b105f0f7` | 2026-12-07 |
| T0.3 | Codebase inventory (19 sections) | Done | `a76c9a58` | 2026-12-07 |
| T1.1 | Font (SF Pro Display) | Done | `f3b4b6d2` | 2026-12-07 |
| T1.2 | Tokens and helpers (`mockSp`, colours, `RiffRedesignShell`) | Done | `381ae2c1` | 2026-12-07 |
| T1.3 | Routes and navigation (`Charts`, `ThisPc`, `History`, `Browse`, `SeeAll`, `WifiSync`, `VideoPlayer`, origin, G7) | Done | `13ec6836` | 2026-12-07 |
| T1.4 | The rail and the Search button | Done | `7b814554` | 2026-12-07 |
| T1.5 | The title bar (G2) | Done | `3eed28c9` | 2026-12-07 |
| T1.6 | Page frame, grounds, and fades | Done | `c995a4a1` | 2026-12-07 |
| T1.7 | Building blocks and `00-kit.png` | Done | `7844ac37` | 2026-12-07 |
| T1.8 | Shell check (`01-home-top`) | Done | `6096618a` | 2026-12-07 |
| T2.1 | Home (`01-home-top`, `01-home-scroll`, `01-home-mood`) | Done | `1cd72d75` | 2026-12-07 |
| T3.1 | Search, before typing (`02-search-empty`) | Done | `35869117` | 2026-12-07 |
| T3.2 | Search, typing (`02-search-typing`) | Done | `90a331ec` | 2026-12-07 |
| T3.3 | Search, results (`02-search-results`) | Done | `fe28e4f1` | 2026-12-07 |
| T3.4 | Charts shelf on Search (`02-search-charts`) | Done | `ca5b7848` | 2026-12-07 |
| T3.5 | Charts page (`11-charts-top`, `11-charts-scroll`, `11-charts-country`) | Done | `4e65adc5` | 2026-12-08 |
| T4.1 | Library (`05-library-*`) | Done | `213e5fa8` | 2026-12-08 |
| T4.2 | On this PC (`14-this-pc-*`) | Done | `9d6f7b56` | 2026-12-08 |
| T4.3 | Downloads (`13-downloads-*`) | Done | `e02e3be3` | 2026-12-08 |
| T4.4 | History (`15-history-*`) | Done | `e09e9cc1` | 2026-12-08 |
| T5.1 | Album (`06-album-*`) | Done | `227279b1` | 2026-12-08 |
| T5.2 | Playlist (`07-playlist-*`) | Done | *(this commit)* | 2026-12-08 |
| T5.3 | See all (`18-see-all-*`) | Not started | — | — |
| T5.4 | Mood and genre (`17-mood-*`) | Not started | — | — |
| T6.1 | Artist (`08-artist-*`) | Not started | — | — |
| T7.1 | Podcasts (`03-podcasts-*`) | Not started | — | — |
| T7.2 | Radio (`04-radio-*`) | Not started | — | — |
| T8.1 | Full player: player & menu (`10-player-player`, `10-player-menu`) | Not started | — | — |
| T8.2 | Full player: lyrics & queue (`10-player-lyrics`, `10-player-queue`) | Not started | — | — |
| T8.3 | Wi-Fi sync in the player (`10-player-phone*`, `-devices`, `-handoff`) | Not started | — | — |
| T9.1 | Settings (`09-settings-*`) | Not started | — | — |
| T9.2 | Wi-Fi sync page & remote player bar (`19-wifi-sync-*`) | Not started | — | — |
| T10.1 | Encore (`12-encore-*`) | Not started | — | — |
| T11.1 | Video player (`16-video-*`) | Not started | — | — |
| T12.1 | Clean-up unused code & shrink lint budgets | Not started | — | — |
| T12.2 | Full redesign-v2 gallery & comparison close-out | Not started | — | — |
| T12.3 | Verification lanes (`--lane desktop`, `--lane pr`) | Not started | — | — |
| T12.4 | Hand-over summary | Not started | — | — |
| T13 | Owner screen check (waits for owner to lift screen hold) | Not started | — | — |

---

## 2. Accepted differences

| Render | Element | Difference | Reason |
|---|---|---|---|
| `11-charts-top`, `11-charts-country` | `India` country pill & anchored country menu X position (~10 px left) | Subtitle `"This week · updated Thursday 3 December"` is ~10 px narrower in SF Pro Display (Skia) than Segoe UI (Edge mockup), shifting the subtitle-aligned pill and menu anchor left by 10 px; all vertical coordinates and box sizes match to 0–1 px. | Genuine SF Pro Display vs Segoe UI glyph-width difference; layout tracks the subtitle cleanly without hardcoded widths. |
| `11-charts-top`, `11-charts-country` | `#1` hero card cover tint (warm umber vs plum `#4a2350`) | Real `rememberArtworkColour` + `pageTone` extraction from the #1 cover artwork (`LOCKED.md`: "a card in its cover's colour") rather than a hardcoded plum override. | Faithful to the real app's dynamic cover colour rule. |
| `05-library-playlists`, `05-library-podcasts` | Outer honeycomb tile count (31 playlists / 9 podcasts vs tiled 900 slots) | Real `LibraryDriftField` renders only the actual playlists (31) or podcasts (9) without duplicating tiles to fill outer rings; every rendered tile overlaps its locked honeycomb slot at 0 px. | §8: never duplicate or fake items to pad a view. |
| `05-library-field`, `05-library-list` | `On this PC` shortcut count (`1,288 files in Music` vs `1,032 files in Music`) | Shortcut reads the real local catalog track count (1,288) rather than a separate hardcoded number. | §8: single real count derived from stored local songs. |

---

## 3. Data gaps

| Page | Element | Why | What would make it possible |
|---|---|---|---|
| Search (before typing) | Tilted album cover on live `Moods & genres` tiles | YouTube Music's `FEmusic_moods_and_genres` `musicNavigationButtonRenderer` sends only a category name, browse endpoint, and `leftStripeColor`, with no cover URL. The tilted cover renders whenever an artwork URL is supplied and is hidden cleanly when none exists (no fake art). | A second per-tile browse lookup or a provider endpoint returning mood thumbnails. |
| Search Charts shelf & Charts page | Week-on-week rank move, `"4th week at number one"`, and `"updated Thursday 3 December"` | YouTube Music's `FEmusic_charts` public browse response omits rank-delta counts, consecutive-weeks-at-#1 counters, and update-date stamps on most responses. Per §8, the movement column, #1 streak label, and updated subtitle are shown only when the provider actually returns them and hidden otherwise. | A provider endpoint returning rank history / chart metadata, or local week-over-week snapshots of `FEmusic_charts`. |
| Library | Saved Podcasts pill count and shows | `AccountLibraryKind` currently fetches Playlists, Favorites, Albums, and Artists, not `FEmusic_library_podcasts`. `LibraryStage` reads `HostSnapshot.savedPodcasts` when populated and hides the pill count / shows `"No saved podcasts yet"` + `"Browse podcasts"` when empty. | Wiring `FEmusic_library_podcasts` into `ProviderLibraryController` alongside the other account library tabs. |
| On this PC | Per-track bit-depth/sample-rate, bitrate, file size, release year, play count, and live folder scan byte totals | `SqliteLibraryRepository` currently stores path, title, artist, album, and duration; per-file audio stream format (`FLAC 24/96`, `MP3 320`), byte size, release year, and local play-count joins are read from `HostSnapshot.localTrackMetadata` / `HostSnapshot.watchedFolders` when present and fall back to extension/codec derivation or `"—"` without inventing values. | Storing probed codec/sample-rate/bit-depth/file-size/year metadata during `LibraryScanner` ingest and exposing live per-root scan progress in `HostSnapshot.watchedFolders`. |
| Downloads | Live transfer ETA (`"about 30 s on Wi-Fi"`, `"· 8 s"`) and separate downloaded Episodes kind | `DownloadJob` stores `(scope, trackId, state, bytes, total, errorCode, updatedMs)` without transfer throughput/ETA or episode-kind classification; `DownloadsStage` displays real `bytes`/`total` and hides ETA or empty Episode counts cleanly when absent. | Recording rolling transfer rate on `DesktopDownloads` and storing media kind (`episode` vs `song`) on `DownloadJob`. |
| History | Per-play origin source (`Radio · …`, `Playlist · …`, `Automix · …`, `Search`, `Moved from your phone`) | `history_occurrence` currently records `(scope, occurrence, track_id, started_ms, updated_ms, listened_ms, completed)` without a play-origin column. `HistoryStage` derives `"D:\Folder · Album"` for `On this PC` plays and `"Album · …"` for YouTube Music plays when album metadata exists, and omits the origin column cleanly whenever unknown per §8. | Adding an optional `origin_kind` / `origin_label` column to `history_occurrence` populated by playback commands and Wi-Fi sync hand-offs. |
| Album | Release date/label footer (`℗ …`) and `Other versions` shelf | Local `DesktopCatalog` albums do not carry copyright/label lines or alternate editions, and YouTube Music browse responses only include them when the album page returns those shelves. `CollectionPage` renders `releaseFooter` and `otherVersions` whenever present and omits them cleanly when empty per §8. | Extracting the strapline/footer and `Other versions` shelf from YouTube Music's album browse response into `CollectionPageModel`. |
| Playlist | Per-song `Added` relative date column and `Top voted` sort order | Local `DesktopCatalog` playlists and YouTube Music `VL…` browse payloads do not currently store per-entry added timestamps or collaborative vote counts. `CollectionPage` displays the `ADDED` column whenever `addedLabelsByTrackId` is populated and disables `Top voted` (`"Voting not available for this playlist"`) and `Newest first`/`Oldest first` (`"No dates on this playlist"`) whenever vote counts or timestamps are absent per §8. | Recording `added_ms` on `playlist_item` rows and parsing YouTube Music collaborative vote counts when available. |

---

## 4. Changed tests

| Test | Old assertion | New assertion | Why |
|---|---|---|---|
| `RenderingContractTest.bundledFontRemainsIdentical` | Hashed `Satoshi-Variable.ttf` or `inter_variable.ttf` against bundled copy. | Hashes all three `sf_pro_display_{regular,medium,bold}.otf` files from `app/src/main/res/font/` against bundled `/fonts/` copies and asserts neither `satoshi_variable.ttf` nor `inter_variable.ttf` is bundled. | T1.1 switched desktop typography to SF Pro Display per §5.2. |
| `WaveBSharedGroundworkTest.bothTypographyAccessorsShareOneSfProDisplayFamily` | Asserted `assertEquals(RiffUsesSatoshi, InterDisplayFamily === InterFamily)`. | Asserts both `InterDisplayFamily` and `InterFamily` resolve to the single `SfProDisplayFamily` instance (`===`). | T1.1 removed `RiffUsesSatoshi` / Inter fallback; keeps BOOT-10 single-family intent. |
| `SidebarTest` | Tested wide `NavigationSidebar` rail collapse, playlist list, Import/Blend buttons, and 5-tab top-level list. | Tests `RiffRailAndSearch`: 4 destinations (`Home`, `Podcasts`, `Radio`, `Library`), independent `Search` round glass button, tab selection & active semantics, origin-backed highlighting for inner routes, and neutral highlight on Settings/Encore. | T1.4 replaced `NavigationSidebar` with the floating glass `RiffRail` + `RiffSearchButton` (G6 removed sidebar playlists; G8 moved New playlist/Import/Blend into Library; Search moved to round button; Settings moved to page avatar; collapse/divider retired). |
| `SidebarDockTest` | Tested `NavigationSidebar` dock width and collapsed rail geometry. | Asserts exact 1920 × 1080 floating bounds (`RiffRail`: 76×288 dp at x=24, y=346; `RiffSearchButton`: 76×76 dp at x=24, y=658, 24 dp gap) and compact 8 dp gap when viewport height < 640 dp. | T1.4 replaced the docked sidebar with the vertically centred floating rail + Search button (`shell.css`). |
| `SidebarScrollTest` | Tested `NavigationSidebar` scroll behaviour with many playlists. | Asserts `RiffRailAndSearch` stays fixed in place across destination changes without scrolling or clipping. | T1.4 removed the playlist list from the sidebar (G6) and fixed the 4-destination rail height at 288 dp. |
| `TitleBarTest` | Tested two-row `TitleBar` with Back/Forward/Refresh, Riff wordmark, search field, account button, `playerOpen`, and `pageUnder` flags. | Asserts single transparent 32 dp strip with Minimize/Maximize/Close (46 dp each = 138 dp total) at top right, empty drag area (`0..1782 × 32` at 1920 wide), native `chromeHitTest` regions, maximized/mini swaps, and tooltips flipping below. | T1.5 applied G2 (single transparent 32 dp window-control strip; Back/Forward/Account move into pages). |
| `PageUnderTopBarTest` | Asserted regular pages started at `y = RiffDesktop.titleBarHeight` (92 dp) and full-bleed pages read `titleBarHeight`. | Asserts both full-bleed and regular pages start at `y = 0`, with full-bleed pages receiving `captionRowHeight` (32 dp) via `LocalPageTopInset`. | T1.5 (G2): pages start at y = 0 under the transparent 32 dp strip and lay out their own title at y = 34. |
| `AccountScreenTest.fourAccountStatesConfirmationAndSidebarUseCommands` | Clicked `"Account and settings"` inside `TitleBar`. | Clicks `"Account and settings"` on `AccountButton` directly (now placed inside page title rows). | T1.5 (G2) removed the account picture from `TitleBar`; preserves the same intent that pressing the account picture opens Settings/Account. |
| `SidebarDockTest.onlyCoverPagesRunUnderTheDock` | Expected `FULL_BLEED_ROUTES` to contain only `AlbumDetail`, `PlaylistDetail`, `ArtistDetail`. | Includes `VideoPlayer` in `FULL_BLEED_ROUTES`. | T1.6 added `VideoPlayer` to `FULL_BLEED_ROUTES` so full-screen video renders edge-to-edge without chrome. |
| `HomeLayoutTest` | Tested November 2026 Home layout: all-caps `"ALEX"` eyebrow, horizontal chip row (`All / Chill / ...`), single-row 160 dp Speed dial with `More` pill and Next/Prev arrows, no page dots. | Tests locked redesign v2 Home: `PageTitleRow` + greeting + Moods button (opening `HomeMoodsSheet` and clearing via `"Leave <Mood>"`), 3×3 128 dp Speed dial with vertical page dots, cover card labels below artwork, round artist tiles, hover play button. | T2.1 rebuilt Home to `LOCKED.md` "Home" and `01-home.html` with the same functional intents. |
| `HomeMarkupTest.albumShelvesFitCleanlyInsideContentWidthAtFixedTileSize` | Asserted horizontal shelf rails extended past the right margin with round paging arrows. | Asserts `Albums for you` fits 7 fixed 232 dp tiles cleanly inside the 1740 dp content width with no overflow. | T2.1 replaced arrow-paged edge-bleeding rails with §7 rule 3 `N across` fixed-tile shelves matching `01-home.html`. |
| `WaveCHomeSearchLibraryTest.forgottenFavouritesStayMutedUntilThePageReachesThem` | Used a 600 dp tall scene expecting `Mixes for you` (~250 dp) to push `Forgotten favourites` below 49% while still composed. | Uses an 800 dp tall scene so `Forgotten favourites` sits below the taller 410 dp `Mixed for you` fan-card band (`y ≈ 664 dp`, below the looked-at line and composed as `muted`). | T2.1 made `Mixed for you` 410 dp tall fan cards per `01-home.html`; preserves the exact muted-until-reached intent. |
| `SettingsStoreTest.roundTripKeepsEveryField` | Expected 59 `DesktopSettings` fields. | Added `chartsCountry = "IN"` and updated count to 60. | T3.1/T3.5 added persistent `chartsCountry` to `DesktopSettings`. |
| `SearchResultsTest` | Asserted `"Results for \"dua\""` heading, dynamic provider-only chip list, two `song_column`s, and `"Lyrics"` pill. | Asserts `"Search"` heading with `"dua"` in `search_query_field`, all 7 locked kind pills + `"Lyrics in downloads"` in order, Songs beside the Best match card (`results_songs` right of `search_top`), and `"Lyrics in downloads"` switching mode. | T3.3 rebuilt Search results to `LOCKED.md` "Search" and `02-search.html` with the same intents. |
| `SearchSortTest.searchStageOffscreenSortChipTogglesBetweenRelevanceAndTitle` | Expected `search_sort` chip on the `All` view header. | Passes `initialFilter = "Songs"` and asserts toggling `search_sort` between `Sort: Relevance` and `Sort: Title` reorders songs alphabetically (unit test of `sortSearchResults` dropping top result stays unchanged). | T3.3 keeps the locked `All` pills row uncluttered (`02-search-results.png`) and shows `SortChip` on narrowed kind views. |
| `LyricsSearchUiTest` | Clicked `"Lyrics"` pill to switch to Lyrics search mode. | Clicks `"Lyrics in downloads"` pill. | T3.3 updated the pill wording to the locked `"Lyrics in downloads"` label. |
| `WaveCHomeSearchLibraryTest.aPillFindsItsShelfHeadingInTheAllPage` | Expected shelf order `Albums, Artists, Playlists` and separate Best match / Songs lazy indices. | Expects locked order `Artists, Albums, Playlists` and index 1 for the combined Best match + Songs split. | T3.3 follows `LOCKED.md` "Search" (`Artists, Albums, Videos, Playlists, Podcasts` below the Best match + Songs split). |
| `LibraryShortcutsTest` | Expected clicking `"On this PC"` to switch locally to a Songs tab and checked pure-white (>200 RGB) pixels for the empty Downloads icon. | Asserts `"On this PC"` dispatches `DesktopCommand.OpenThisPc` and checks accent-tinted icon pixels in the 40 dp Downloads badge. | T4.1/T4.2 moved On this PC to `WorkspaceRoute.ThisPc` and uses the locked pink-tinted Downloads icon badge (`05-library.html`). |
| `LibraryTabsTest` | Tested November 2026 Library layout: 8 chips including `"History"`, tile grids with `library_tile_square:`/`library_tile_round:`, standalone `"Blend with a friend"` button, no `"New playlist"` button. | Tests locked Redesign v2 Library: 7 kind pills (`All, Albums, Artists, Playlists, Liked songs, Songs, Podcasts`), default widened Drift field with front tile & caption bar, Field/List toggle with `library_az_rail`, G8 `+ New playlist` pop-out menu (`New playlist`, `Import a playlist`, `Blend with a friend`), History head button (`OpenHistory`), and account collections opening via `BrowseProvider`. | T4.1 rebuilt Library to `LOCKED.md` "Library", `05-library.html`, and G8 while preserving every functional intent. |
| `WaveCHomeSearchLibraryTest` (`libraryOffersDriftFieldAndListSwitch`, `theSignedOutAllPillIsWideEnoughAndInOrder`) | Tested the Songs-tab `library_view:list/table/drift` switcher and 48 dp tall `Role.RadioButton` chips. | Preserves `libraryViewModes` check, tests Library's default Drift field + front-item play + Field/List toggle, and verifies locked 40 dp tall `Role.Tab` kind pills with `>= 47 dp` width on `"All"` and clean horizontal order. | T4.1 moved Library's default view to the widened Drift field with Field/List switch (`05-library.html`); the local Songs List/Table/Drift switch moves to `On this PC` in T4.2. |
| `KeyboardAndMotionAuditTest.sidebarNavigationMovesFocusToPageHeading` | Closed `ImageComposeScene` immediately after 12 frames (192 ms) on the final route while `AnimatedContent` (`screenMs = 420 ms`) was still exiting. | Keeps every 12-frame focus assertion unchanged and adds `ws.settle(30)` after the loop before `scene.close()`. | Prevents Compose Multiplatform's `RectManager.indexInRectList` teardown exception when disposing an active `AnimatedContent` exit transition. |
| `SidebarDockTest.onlyCoverPagesRunUnderTheDock` | Expected `FULL_BLEED_ROUTES` to contain `AlbumDetail`, `PlaylistDetail`, `ArtistDetail`, `VideoPlayer`. | Includes `WorkspaceRoute.Downloads` in `FULL_BLEED_ROUTES`. | T4.3 rebuilt Downloads as a full-bleed split cover page (`13-downloads.html`) whose 3×3 mosaic runs edge-to-edge under the floating rail. |
| `DownloadsPageTest` | Tested November 2026 Downloads layout: single-column header line `"4 songs · … · /tmp/downloads"`, `All / Ready offline / Downloading N` chips, search behind an icon, and `"No downloads yet"`. | Tests locked Redesign v2 Downloads (`13-downloads.html`): left teal cover pane with folder & Shuffle/Play/Change folder, collapsible `Arriving` glass card above ready songs with `Pause all` and per-row status/actions, `Songs / Albums / Playlists / Episodes` kind pills, visible `"Search downloads"` filtering, Ready offline mint tick, Song menu `Remove download`, Undo toast, and `"Nothing downloaded yet"` empty state. | T4.3 replaced the November 2026 Downloads layout per owner lock ("disregard earlier prompt, dont have to keep the current layout", `LOCKED.md` "Downloads") while preserving every functional intent. |
| `CollectionPageTest`, `WaveCQueueArtistCollectionTest` | Asserted November 2026 9:7 cover/list split (`1440 * 9/16`), one-line description above Play on cover, icon-hidden search field, and `"Rename"` in More menu. | Tests locked Redesign v2 Album/Playlist (`06-album.html`, `07-playlist.html`): 900 dp sticky left cover split at 1920 (proportional at 1440, stacked below 1100), over-cover title/details/Shuffle-Play-Save, right-side description + Download all songs + always-visible search field + Sort chip, `"Rename playlist"` / `"Delete playlist"` on editable playlists only, album track numbers, and play counts (`collection_plays:<id>`). | T5.1/T5.2 rebuilt `CollectionPage` to `LOCKED.md` "Album" and "Playlist" while preserving every functional intent (`CollectionSaveHostTest`, `RemovePlaylistSongTest`, `SelectionUiTest`). |

---

## 5. Plan corrections

| Plan statement | What the code showed | Action taken |
|---|---|---|
| §10 references `$D/ui/screens/ScreenComponents.kt` | Actual path is `$D/ui/kit/ScreenComponents.kt` | Recorded in T0.3 inventory; will inspect/reuse `$D/ui/kit/ScreenComponents.kt`. |
| §12 T0.3 table omits `ui/screens/` and `ui/player/` prefixes on several files and names `PodcastFilm` inside `PodcastsStage.kt` | Those files live under `$D/ui/screens/` (`LibraryTiles.kt`, `LibraryCollections.kt`, `LibraryTable.kt`, `LibraryTables.kt`, `CollectionPage.kt`, `ImmersiveCollection.kt`, `CollectionState.kt`, `ArtistPage.kt`, `ArtistShelfStage.kt`, `CatalogPage.kt`, `SettingsStage.kt`, `WifiSyncStage.kt`, `DiagnosticsStage.kt`, `Turntable.kt`, `FullPlayerBackdrop.kt`, `PhoneLyricsStage.kt`, `EncorePage.kt`, `HeapPhysics.kt`) and `$D/ui/player/` (`QueuePanel.kt`, `RemotePhonePlayer.kt`); `LibraryTools.kt` and `CatalogBrowserStage.kt` live at `$D/`; `PodcastsStage.kt` defines `PodcastFilmStage`, `PodcastRuler`, and `PodcastShowPage`. | Corrected full paths in the T0.3 inventory below. |
| §6 says "Use `Modifier.riffEdgeFade`" for top and bottom fades | `$D/ui/kit/RouteHost.kt:42` defines `Modifier.riffEdgeFade()` as a deliberate no-op (`= this`) to avoid per-frame `CompositingStrategy.Offscreen` allocation churn. | Will draw the top (96 dp, 72 % black when scrolled) and bottom (150 dp, 62 % black) gradient overlays directly in the shell/page frame in T1.6 without `CompositingStrategy.Offscreen`. |
| §5.1 says "Do not use `phoneTracked()` for redesign styles: the mockups already set their tracking. Where a mockup sets none, use `0.em`." | `$D/ui/theme/RiffText.kt:76` unconditionally applies `style.phoneTracked()`, which overwrites any `letterSpacing <= 0f` (including `0.em` and negative CSS tracking). | Will add `tracked: Boolean = true` to `RiffText` in T1.2 so redesign text keeps exact CSS letter-spacing without breaking legacy callers. |
| §9.1 says `OffscreenGallery.renderScreen` + `OffscreenGallery.Shell` with output `artifacts/desktop/gallery/redesign-v2/` and exact locked PNG names | `renderScreen` appended `-${w}x${h}-${scale}.png`; `Shell` did not wrap in `RiffTheme(true)` (missing 1.12× `textScale`); `build.gradle.kts` passed `artifacts/desktop/gallery/current` by default. | Added `exactName: Boolean = false` to `renderScreen`, optional `catalog`/`shellBackground` to `Shell`, redirected default `"current"` → `"redesign-v2"`, and wrapped `Shell` in `RiffTheme(true)` inside `RedesignGallery`. |
| §6 says `LivingGlow.kt` / `ShellBackdrop.kt` match CSS glow geometry | Radial centres (`8%/10%`, `92%/3%`, `55%/22%`) and radii (`height * 0.36f`, `height * 0.31f`) match `shell.css`, but vertical gradient ends at `0.68f` (vs CSS `0.53f`) and `GlowAlpha` is `1.0 / 0.9 / 1.0 / 0.95 / 0.75` (vs CSS `0.74 / 0.42 / 0.62 / 0.58 / 0.36`). | Will align in T1.6 while preserving contrast guards. |
| `bar.js` draws 16 px corners on `.pbar` | `RiffPlayerBarTokens.kt:37` uses `corner = 22.dp`; `LOCKED.md` (Rank 1) states "Player bar: the app's current one, kept as it is (`PlayerBar.kt`, `RiffPlayerBarTokens.kt`)". | Keeping `PlayerBar.kt` and `RiffPlayerBarTokens.kt` unchanged (except remote-control styling in T9.2). |
| T1.3 says "Extend `NavigationControllerTest`, `RouteHostTest` and `RouteUiTest` for them (`RouteContractTest` is about audio routes; leave it alone)." | `RouteHostTest` and `RouteUiTest` are also about audio output routes (`OutputRouteMonitor` / `RouteOptions`), not navigation routes. | Extended `NavigationControllerTest` for all 7 new routes, commands, origin inheritance, and G7; kept `RouteHostTest` and `RouteUiTest` intact and verified green. |

---

## 7. T0.3 Codebase inventory (19 sections)

Verified against disk on 7 December 2026 (`$D` = `desktop/src/main/kotlin/com/musicglass/desktop`, `$A` = `app/src/main/java/com/musicglass/personal`).

| # | Section | Current desktop files (`$D/…` & `desktop-data`) | Android reference files (`$A/…`, per `LOCKED.md` & plan) |
|---|---|---|---|
| 1 | Shell | `DesktopWorkspace.kt`, `NavigationSidebar.kt`, `WorkspaceLayout.kt`, `WorkspaceDivider.kt`, `WorkspaceModels.kt`, `Main.kt`, `WindowsChrome.kt`, `host/NavigationController.kt`, `ui/shell/TitleBar.kt`, `ui/shell/StageInsets.kt`, `ui/shell/PlayerBar.kt` (unchanged), `ui/shell/PlayerTimeline.kt`, `ui/shell/VolumePill.kt`, `ui/theme/RiffPlayerBarTokens.kt`, `ui/theme/ShellBackdrop.kt`, `ui/theme/LivingGlow.kt`, `ui/theme/AmbientPalettes.kt`, `ui/kit/RouteHost.kt` | `RiffApp.kt`, `DesignTokens.kt`, `PageColour.kt`, `AmbientTheme.kt`, `EdgeFade.kt`, `RiffKyantTabs.kt`, `RiffKyantBottomTabs.kt`, `ShellRail.kt`, `ShellChrome.kt`, `ShellNavigation.kt` |
| 2 | Home | `ui/screens/HomeStage.kt`, `ui/screens/SpeedDial.kt`, `ui/screens/HomeMoods.kt`, `ui/screens/EncoreMixShelf.kt`, `catalog/HomeFeedPolicy.kt`, `catalog/EncoreMixes.kt`, `host/HomeFeedController.kt`, `ui/theme/RiffHomeTokens.kt` | `HomePage.kt`, `HomeShelves.kt`, `HomeSpeedDial.kt`, `HomeMoods.kt`, `Moods.kt`, `PageColour.kt` |
| 3 | Search | `ui/screens/SearchStage.kt`, `ui/screens/SearchInput.kt`, `ui/screens/SearchDropDown.kt`, `DesktopSearchSuggestions.kt`, `catalog/SearchHistoryStore.kt`, `catalog/DesktopLyricsSearch.kt`, `catalog/LyricsSearch.kt`, `ui/theme/RiffSearchTokens.kt` | `SearchPage.kt`, `SearchBest.kt`, `SearchDock.kt`, `SearchHistory.kt`, `SearchRecent.kt`, `SearchResults.kt`, `SearchSuggestions.kt`, `LyricsSearch.kt` |
| 4 | Podcasts | `ui/screens/PodcastsStage.kt` (`PodcastFilmStage`, `PodcastRuler`, `PodcastShowPage`), `catalog/EpisodeDetails.kt`, `desktop-data/.../EpisodeProgressRepository.kt` | `PodcastPage.kt`, `PodcastStage.kt`, `PodcastFilm.kt`, `PodcastRuler.kt`, `PodcastShelves.kt`, `PodcastShowPage.kt`, `EpisodeFilm.kt`, `EpisodeProgress.kt` |
| 5 | Radio | `ui/screens/RadioStage.kt` (`RadioBuilding`, `RadioWindow`, `RadioRoom`), `catalog/RadioCatalog.kt`, `desktop-data/.../RadioRoomRepository.kt` | `RadioPage.kt`, `RadioBuilding.kt`, `RadioStations.kt`, `RadioCatalog.kt`, `RadioRoom.kt`, `RadioRooms.kt`, `RoomControls.kt`, `AudioOutputControls.kt` |
| 6 | Library | `ui/screens/LibraryStage.kt`, `ui/screens/LibraryTiles.kt`, `ui/screens/LibraryCollections.kt`, `ui/screens/LibraryTable.kt`, `ui/screens/LibraryTables.kt`, `ui/screens/AccountLibraryStage.kt`, `ui/screens/ImportStage.kt`, `ui/screens/BlendStage.kt`, `LibraryTools.kt`, `ui/kit/DriftField.kt`, `ui/kit/DriftLayout.kt`, `ui/theme/RiffLibraryTokens.kt` | `LibraryPage.kt`, `LibraryShortcuts.kt`, `LibraryItems.kt`, `LibraryField.kt`, `DriftField.kt`, `DriftLayout.kt`, `LibraryList.kt`, `LibraryState.kt` |
| 7 | Album | `ui/screens/CollectionStage.kt`, `ui/screens/CollectionPage.kt`, `ui/screens/ImmersiveCollection.kt`, `ui/screens/CollectionState.kt`, `catalog/CollectionPageSource.kt`, `catalog/PlayCountEnricher.kt`, `catalog/RecordDetails.kt`, `ui/theme/RiffCollectionTokens.kt`, `ui/theme/RiffImmersiveTokens.kt` | `ImmersiveCollection.kt`, `CollectionTools.kt`, `RecordDetails.kt`, `SongActionMenu.kt`, `PageColour.kt` |
| 8 | Playlist | `ui/screens/CollectionStage.kt`, `ui/screens/CollectionPage.kt`, `ui/screens/ImmersiveCollection.kt`, `ui/screens/CollectionState.kt`, `catalog/AccountMutations.kt`, `ui/UndoNotices.kt` | `ImmersiveCollection.kt`, `CollectionTools.kt`, `PlaylistEditing.kt`, `PlaylistSortRequest.kt`, `SongActionMenu.kt`, `UndoNotices.kt` |
| 9 | Artist | `ui/screens/ArtistStage.kt`, `ui/screens/ArtistPage.kt`, `ui/screens/ArtistShelfStage.kt`, `catalog/RecordDetails.kt`, `ui/screens/CatalogPage.kt`, `CatalogBrowserStage.kt` | `ArtistPage.kt`, `ArtistSongs.kt`, `RecordShelf.kt`, `RecordDetails.kt`, `RecordCard.kt`, `RecordWall.kt`, `RecordPosters.kt` |
| 10 | Settings | `ui/screens/SettingsHome.kt`, `ui/screens/SettingsStage.kt`, `ui/screens/DiagnosticsStage.kt`, `ui/screens/StorageSettingsCard.kt`, `ui/screens/TransitionTile.kt`, `ui/screens/DataTransferStage.kt`, `ui/screens/ScrobblingPanel.kt`, `ui/screens/AccountStage.kt`, `ui/screens/SignInStage.kt`, `host/SettingsStore.kt`, `ui/theme/RiffSettingsTokens.kt` | `SettingsScreen.kt`, `SettingsBento.kt`, `SettingsSound.kt`, `SettingsMoods.kt`, `SettingsSections.kt`, `SettingIcons.kt` |
| 11 | Full player | `ui/screens/FullPlayer.kt`, `ui/screens/Turntable.kt`, `ui/screens/TurntableStage.kt`, `ui/screens/FullPlayerBackdrop.kt`, `ui/screens/PhoneLyricsStage.kt`, `ui/screens/NowPlayingStage.kt`, `ui/screens/PlayerDeck.kt`, `ui/screens/VisualizerStrip.kt`, `ui/screens/AboutSongOverlay.kt`, `ui/player/PlayerPanels.kt`, `ui/player/PlayerPanel.kt`, `ui/player/QueuePanel.kt`, `ui/player/RemotePhonePlayer.kt`, `ui/player/PlayerLyricRow.kt`, `ui/player/PlayerLyricSweep.kt`, `ui/lyrics/LyricsPanel.kt`, `ui/lyrics/LyricsShare.kt`, `ui/lyrics/LyricsTiming.kt`, `ui/lyrics/SeekLyric.kt`, `ui/theme/RiffTurntableTokens.kt`, `ui/theme/RiffLyricsPageTokens.kt`, `ui/theme/RiffPlayerStripTokens.kt` | `NowPlaying.kt`, `PlayerDeckParts.kt`, `PlayerBottomRow.kt`, `PlayerActionMenu.kt`, `PlayerArtwork.kt`, `PlayerBackdrop.kt`, `PlayerLyricLine.kt`, `LyricsPanel.kt`, `LyricsKaraoke.kt`, `LyricGapDots.kt`, `QueuePage.kt`, `QueueRows.kt`, `QueueTime.kt`, `WifiSyncPlayer.kt`, `WifiSyncRemoteScreen.kt` |
| 12 | Charts | *New* (`WorkspaceRoute.Charts`, plus shelf in `ui/screens/SearchStage.kt`, fetched via `DesktopProvider.catalog("FEmusic_charts", ...)`) | *(None — desktop follows Search/list/shelf/pop-out rules)* |
| 13 | Encore | `ui/screens/EncoreStage.kt`, `ui/screens/EncorePage.kt`, `ui/screens/HeapPhysics.kt`, `ui/encore/EncoreDataSource.kt`, `ui/encore/EncoreArtistPhotos.kt`, `DesktopEncore.kt`, `DesktopEncoreExport.kt`, `DesktopEncoreGenres.kt`, `DesktopEncoreStories.kt`, `desktop-data/.../encore/EncoreRepository.kt`, `desktop-data/.../EncoreRollup.kt` | `EncoreScreen.kt`, `EncoreHead.kt`, `EncoreHeap.kt`, `HeapPhysics.kt`, `EncoreClose.kt`, `EncoreCharts.kt`, `EncoreDays.kt`, `EncoreDial.kt`, `EncoreFacts.kt`, `EncoreFactCards.kt`, `EncoreTop.kt`, `EncoreCoins.kt`, `EncoreRecap.kt`, `EncoreText.kt` (plus `docs/prototypes/0.46.0/encore-heap.html`) |
| 14 | Downloads | `ui/screens/DownloadsStage.kt`, `DesktopDownloads.kt`, `DownloadLocations.kt`, `desktop-data/.../DownloadRepository.kt`, `ui/UndoNotices.kt` | `DownloadsScreen.kt`, `DownloadState.kt`, `OfflineDownloadEngine.kt`, `ImmersiveCollection.kt` |
| 15 | On this PC | *New route `WorkspaceRoute.ThisPc`* (replaces Songs tab in `ui/screens/LibraryStage.kt`, `ui/screens/LibraryTable.kt`, `ui/screens/LibraryTables.kt`, `LibraryScanner.kt`, `Mp4Tags.kt`, `ui/kit/RiffDragAndDrop.kt`, `desktop-data/.../SqliteLibraryRepository.kt`) | `OnDeviceScreen.kt`, `LocalAudioRepository.kt`, `PhonePlaylistsScreen.kt` |
| 16 | History | *New route `WorkspaceRoute.History`* (replaces `ui/screens/SelectionHistoryStage.kt`, `DesktopEncore.kt` `selectingHistory`, `desktop-data/.../encore/EncoreRepository.kt`) | `LibraryHistoryScreens.kt`, `ListeningHistory.kt` |
| 17 | Video player | `ui/player/FullScreenPlayer.kt`, `ui/player/PlaybackMode.kt`, `video/WindowsVideoDecoder.kt` | `FullScreenPlayer.kt`, `FullScreenPlayerParts.kt`, `FullScreenPlayerState.kt`, `PlaybackMode.kt`, `NativeVideo.kt` |
| 18 | Mood and genre | *New route `WorkspaceRoute.Browse`* (replaces `CatalogBrowserStage.kt`, `ui/screens/CatalogPage.kt` for mood/genre browse IDs) | `CatalogScreens.kt`, `Moods.kt`, `PageColour.kt` |
| 19 | See all | *New route `WorkspaceRoute.SeeAll`* (replaces `CatalogBrowserStage.kt`, `ui/screens/CatalogPage.kt`, integrates `ui/screens/ArtistShelfStage.kt`) | `CatalogScreens.kt`, `ArtistShelfScreen.kt`, `RecordWall.kt`, `RecordPosters.kt` |
| 20* | Wi-Fi sync | *New route `WorkspaceRoute.WifiSync`* (replaces `ui/screens/WifiSyncStage.kt`, integrates `sync/DesktopWifiSyncController.kt`, `sync/DesktopPairedPhones.kt`, `sync/DesktopSyncPlayback.kt`, `sync/DesktopSyncStore.kt`, `sync/SyncSettingsCopy.kt`, `ui/player/RemotePhonePlayer.kt`, `ui/screens/PhoneLyricsStage.kt`, `ui/shell/PlayerBar.kt` remote state) | `WifiSyncScreen.kt`, `WifiSync.kt`, `WifiSyncPlayer.kt`, `WifiSyncRemoteScreen.kt`, `AudioOutputControls.kt` |

*(Shell + 19 page sections = 20 rows above; Wi-Fi sync also spans the Full player and PlayerBar remote state.)*

---

## 6. Questions for the owner

*(None yet.)*
