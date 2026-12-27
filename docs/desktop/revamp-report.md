# Riff for Windows: how it could be revamped

24 December 2026. Research only: nothing was built, and no app code, test or setting was changed. The app was read as it is on disk on `fix/desktop-list-1`, uncommitted work included.

**Built on 25 December 2026.** You gave the go-ahead that night. What was built, what was left out and what still needs you is in [section 10](#10-build-log). Sections 1 to 9 are kept as they were written before the work.

**Updated three times the same day with your decisions.** The second time you said yes to every feature that was still open, the third time to every repair. All decisions are listed in section 8, and the plan in section 7 follows them. Where older text argues for something else, your decision counts.

---

## 1. Summary

> **You can do one thing today.** Open Settings › Library & privacy and set "Keep listening history" to **Forever**. Its default is 90 days, and older plays are deleted for good. The new default you chose may not reach this PC by itself (problem 43).

### The ten most important findings

1. **Listening statistics disappear after 90 days unless you change a setting.** Encore can then never show last year (problem 43).
2. **Several controls do not do what they say.** The chart country, the Videos pill, Captions, "Show visualizer" and Data saver are the clearest (29–33).
3. **Search holds back results it already has.** It first fetches and stores the cover of every song (1).
4. **Queue and lyrics cannot stay open beside a page.** They cover the app, and the player bar has no Queue button (20, 23).
5. **Artist and album pages arrive full and are shown half empty.** Biography, audience, album text and other editions are already downloaded (44).
6. **One reply Riff already fetches holds much more than it uses.** The whole replay curve is in it, and for some recordings the writers, producers or a mix's track list (section 3).
7. **Almost every page has its own song row.** So links, picking and dragging differ from page to page, and any new look must be made about fifteen times (15).
8. **Names look like links but are not.** Clicking an artist's name in most rows plays the song (21).
9. **The signed-in Library is unreliable.** Play on an album only opens it, Add to queue does nothing, and a failed load looks like an empty library (35, 36).
10. **Finished work is out of reach.** DJ order, "your history with this song", "loved, then stopped" and moving songs in account playlists are written, but no button leads to them (features 3, 4, 6 and 44).

### What you decided

**The current design stays, and gets finished.** Riff keeps its look and layout: no side panel, no playlists in the sidebar, no smaller album cover, and Library still opens with the drifting covers. Inside that look come fuller artist and album pages, the replay curve, credits and a Ctrl+K command box. "Play next" becomes the only queue action. All pages get one shared song row and menu. **Every other feature in section 5 is a yes too**: 57 of the 59, all but the side panel and playlists in the sidebar. So are all the repairs in section 2, except where one would change the design. Section 8 has every decision.

### What comes first

These are the biggest pieces from the first six of the 14 steps in section 7.

| | What | Work |
|---|---|---|
| 1 | Upgrade the YouTube library and test playback again | Unknown until tried |
| 2 | Keep listening history for good, and repair or hide the controls that mislead (29–34) | Mostly small; the full Charts page comes with step 6; captions are hidden, not built |
| 3 | Show search results at once, covers after | Small |
| 4 | Fill the artist and album pages with what already arrives | Small to medium |
| 5 | One song row and one menu in today's look, with linked names and a visible mark on picked songs. **Decided: yes** | Large, page by page |

---

## 2. Problems in today's app

**How to read the tables**

- **Hurt:** how much it bothers you. **Work:** S is one or two places, M several, L many places or a new part.
- **Proof** is a place in the code, there for whoever does the work. Unless it starts with another folder, it is under `desktop/src/main/kotlin/com/musicglass/desktop/`.
- Everything was read in the code unless marked **guess**. Only problem 5 was measured. All other speed statements come **from reading the code**; section 7 says how to measure them.
- **Decided** marks a problem your decisions of 24 December settle or change.
- Each group has its worst problems first. Problems already fixed in the 22 December plan are left out.

### Faster

| # | Page | What happens | Hurt | Work | Proof |
|---|---|---|---|---|---|
| 1 | Search | YouTube's songs wait until every cover is fetched and stored, eight at a time. One stuck cover can hold the list for 20 s or more. (Songs on this PC do show at once) | High | S | `host/ProviderCommands.kt:210-217`, `DesktopLibraryController.kt:171,205` |
| 2 | First song, signed in | About every 12 hours, a song not yet stored first tries your account. Comments in the code say this fails after seconds. Then the signed-out way plays it | High | S | `AudioWorkerMain.kt:220-252` |
| 3 | Search | If the first answer has no clear match, it also waits for a second search, and sometimes two more requests | Medium | M | `DesktopProvider.kt:291-311` |
| 4 | Album, artist, playlist | A first visit says "Loading catalog…". The title and cover you just clicked are not carried over | Medium | M | `CatalogBrowserStage.kt:94`, `host/ProviderCommands.kt:255` |
| 5 | Start and first visits | **Measured on 24 December** (packed app, empty profile): ready 7.1 s after launch. Slowest frame on a first visit: Podcasts 36 ms, Radio 33, Search 27, Library 21; going back, 24 at most. Movement looks smooth below about 17 ms. I found no single cause for the slow start, so it needs measuring first | Medium | M | Your measurements |
| 6 | Long lists | Play counts are asked for every row, not only the visible ones: at worst about 2,500 requests for 2,000 songs (calculated) | Low | S | `ui/screens/CollectionPage.kt:152-155`, `catalog/PlayCountEnricher.kt:27` |
| 7 | Long playlists | All parts are stored, but only the first is read back on a new visit | Low | S | `host/ProviderCommands.kt:268-270` |

### Smoother

| # | Page | What happens | Hurt | Work | Proof |
|---|---|---|---|---|---|
| 8 | Full player | The moving colour background draws 30 times a second but wakes the app at every screen refresh, and each drawing covers the whole window. Probably the most expensive thing Riff draws (**guess**) | High | M | `ui/theme/LivingBackdrop.kt:235-241`, `ui/screens/FullPlayerBackdrop.kt:210` |
| 9 | Library's drifting covers | When the middle cover changes, 45 to 80 visible covers are rebuilt (calculated) | Medium | M | `ui/screens/LibraryDriftField.kt:231-268` |
| 10 | Any list with the playing song | Three tiny bars wake the app at every refresh while music plays. Twelve steps a second would look the same | Medium | S | `ui/kit/RedesignMediaBlocks.kt:66` |
| 11 | Reduce motion | Animated covers keep playing, though the help says "Turn off animations". Windows' own animation switch is ignored. **Decided:** follow Windows' switch (feature 18), and Reduce motion stops the animated covers too | Medium | S | `ui/screens/FullPlayer.kt:212`, `ui/screens/CollectionPage.kt:189` |
| 12 | Podcasts | Round corners are cut out of covers tilted in 3D. This is close to the fault already fixed in the sidebar | Medium | M | `ui/screens/PodcastsStage.kt:716-728,1393` |
| 13 | Pointing at things | Song rows change at once, the sidebar takes 160 ms, some covers mix both. One short fade everywhere would feel calmer | Low | M | `ui/kit/RedesignMediaBlocks.kt:152`, `ui/kit/ProviderTile.kt:69,88` |
| 14 | Playlists, Downloads, History | Rows do not slide when a song is removed or moved, so the list probably jumps (**guess**) | Low | M | `ui/motion/SoftItem.kt:22` |

### Sleeker

| # | Page | What happens | Hurt | Work | Proof |
|---|---|---|---|---|---|
| 15 | All pages | Thirteen pages have a private song row. The shared one is used by This PC only. The shared menu is used by about half the pages; the others have five private ones with different items. **Decided:** one shared row and one menu, page by page | High | L | `ui/kit/RedesignMediaBlocks.kt:132`; private rows such as `ui/screens/SearchStage.kt:2281`, `CollectionPage.kt:1217`, `SeeAllStage.kt:1314` |
| 16 | Laptop screens | At 1366×768 an album gives 44% of the width to the cover and shows about 8 songs (calculated). A Home shelf shows only the cards that fit; the rest cannot be reached unless YouTube sent a "See all". **Decided:** the album cover keeps its size; only the shelves are left to fix | High | M | `ui/theme/RiffRedesignCollectionTokens.kt:16-22`, `ui/screens/HomeStage.kt:1117-1122` |
| 17 | All pages | Loading and errors look different everywhere: grey boxes, a line of text, or nothing. Podcasts and Radio can show technical words such as "IllegalStateException" | Medium | M | `CatalogBrowserStage.kt:94`, `host/PublicFeedController.kt:75` |
| 18 | All pages | Sizes and colours are not one system: 46 files, about 36 text sizes, 36 corner sizes and 78 near-greys. About 680 of the values look unused (text search; the compiler must confirm) | Medium | L, in steps | `ui/theme/` |
| 19 | Album, playlist | On the lightest cover colours, small grey text becomes too faint to read easily: about 3:1 contrast, where 4.5:1 is the usual minimum (calculated) | Medium | S–M | `ui/theme/ArtworkTone.kt:25-36`, `ui/theme/RiffRedesignCollectionTokens.kt:109` |

### More interactive

| # | Page | What happens | Hurt | Work | Proof |
|---|---|---|---|---|---|
| 20 | Queue and lyrics | They cannot be seen beside a page. The side column was removed on purpose in November. **Decided:** it stays that way; the player bar gets a Queue button (23) | High | L | `WorkspaceLayout.kt:75`, `host/ShellCommands.kt:221-233` |
| 21 | Everywhere | Artist and album names in most rows are plain text: clicking one plays the song. In the player bar, title and artist only open the player. Column titles (TITLE, ALBUM, TIME) do not sort. **Decided:** comes with the shared row (feature 34) | High | M | `ui/screens/CollectionPage.kt:1387-1400,1494`, `ui/shell/PlayerBar.kt:182-215` |
| 22 | Albums, playlists | You can pick several songs, but picked songs look the same as the others | High | S | `ui/screens/CollectionPage.kt:1242-1246` |
| 23 | Player bar | No Queue button. Ctrl+J and Ctrl+Shift+L say "Toggle" but only open. **Decided:** add the button | Medium | S | `ui/shell/PlayerBar.kt:231-271`, `app/ShortcutRegistry.kt:19-20` |
| 24 | Everywhere | A song can be dragged only from two old lists, and dropped only on the player bar. Never onto a playlist or the queue. (Playlists will not join the sidebar). **Decided:** comes with the shared row | Medium | L | `ui/kit/RiffDragAndDrop.kt:20-59`, `ui/kit/ScreenComponents.kt:25` |
| 25 | Most pages | No picking of several songs on Home, normal Search results, artist, Charts, Browse, See all, History, Downloads, This PC or the queue. **Decided:** comes with the shared row | Medium | M | Allowed only at `ui/screens/CollectionPage.kt:1276,1456` and `ui/kit/ScreenComponents.kt:25` |
| 26 | Browse | The white play circle on a cover is only a drawing. Clicking it opens the page. **Decided:** covers get a real play button (feature 30) | Medium | M | `ui/screens/BrowseStage.kt:799-810` |
| 27 | Queue | Mouse only: Remove appears only under the pointer, moving is only by dragging, and there is no right-click menu. **Decided:** comes with the shared row; the queue is the last page to get it | Medium | M | `ui/screens/FullPlayerRedesignPanels.kt:1829` |
| 28 | Undo | It covers one removed queue song, playlist edits, one download, DJ order and cleared searches. Not a replaced queue or a cleared history. "Not interested" can be undone only in Settings | Medium | M | `ui/UndoNotices.kt:83-95` |

### More intuitive

**Controls that mislead**

| # | Page | What happens | Hurt | Work | Proof |
|---|---|---|---|---|---|
| 29 | Charts | Choosing a country changes only the label. YouTube wants the country in another field; with it, the US and India gave different charts. Riff also offers only 13 of about 70 countries, never shows the up and down arrows, and says nothing when loading fails. **Decided:** charts that work (feature 31) | High | M | `host/ProviderCommands.kt:460-482`, `catalog/ExploreModels.kt:147,187`; replies `L_charts_US`, `L_charts_IN` |
| 30 | Search | "Videos" means live streams only. Music videos sit among the songs, so it can say there are none. **Decided:** the pill asks YouTube for music videos | High | S | `ui/screens/SearchStage.kt:1476` |
| 31 | Full-screen video | Captions (and the C key) do nothing | Medium | S to hide, L to build | `ui/player/FullScreenPlayer.kt:568`, `ui/player/EpisodePlayerRedesign.kt:267` |
| 32 | Settings | Data saver says it works "on metered links" (connections with a data limit) but lowers quality everywhere | Medium | S | `DesktopStreamingPolicy.kt:15`, `ui/screens/SettingsRedesign.kt:1278` |
| 33 | Settings | "Show visualizer" feeds only an old player page that no longer opens. "Global shortcuts" promises media keys but sets up Ctrl+Alt+P, arrows and R | Medium | S | `host/ShellCommands.kt:157`, `DesktopOSCoordinator.kt:191` |
| 34 | Add to queue | One song plays next, after others you queued. Several picked songs go to the very end, behind the radio. Same words, two results. **Decided:** one action, "Play next", always right after the current song. Today's "Play next" for picked songs also waits behind songs queued earlier, so that changes too | Medium | S | `host/QueueCommands.kt:28,41-53`, `host/QueueOrder.kt:27-32` |

**Library and signing in**

| # | Page | What happens | Hurt | Work | Proof |
|---|---|---|---|---|---|
| 35 | Library, signed in | Play on an album, artist or playlist only opens the page. Add to queue does nothing and says nothing | High | M | `ui/screens/LibraryStage.kt:307,433` |
| 36 | Library | Loading and failing both look like an empty library | High | S | `ui/screens/LibraryStage.kt:385` |
| 37 | Library, signed in | "New playlist" makes one on this PC, but the Playlists page then shows only the account's, as you asked on 11 December. So the new one seems to vanish. **Decided:** new ones are made on YouTube Music, and those that exist only on this PC show too, marked "On this PC" | High | M | `ui/screens/LibraryStage.kt:122-125,476` |
| 38 | Signing in | It is behind the round picture: Settings, "Your account / Manage account", then sign in. The first pop-up is a tip about pasting links. After signing in you usually land on the account page. **Decided on 25 December:** it stays so. The picture always opens Settings, and signing in is one step further | Medium | S | `ui/shell/TitleBar.kt:97`, `ui/WhatsNew.kt:95` |
| 39 | Library | "A to Z" keeps YouTube's order when nothing is typed | Medium | S | `ui/screens/LibraryStage.kt:821` |
| 40 | This PC | The locked design has a card for each watched folder. The app draws them, but nothing ever fills the list, so they cannot appear. I also found no way to stop watching a folder. **Decided:** build the cards (feature 36) | Medium | S–M | `host/HostSnapshot.kt:459`, `DesktopWorkspace.kt:348` |
| 41 | Library | The drifting covers are pretty but slow for finding one thing: no search, sort or letters. The list view is forgotten at each restart. **Decided:** the drifting covers stay first | Medium | S–M | `ui/screens/LibraryStage.kt:59,109` |
| 42 | Signed out | A heart saves to "Saved locally", while "Liked songs" stays empty | Medium | S | `ui/screens/LibraryStage.kt:115,1415` |

**Information that is lost**

| # | Page | What happens | Hurt | Work | Proof |
|---|---|---|---|---|---|
| 43 | Encore, History | See the box below | High | S | `desktop-data/…/Models.kt:28`, `desktop-data/…/Repositories.kt:243-300` |
| 44 | Artist, album | Biography, audience, views, subscribers, album text, other editions and similar records arrive but are not shown. Only the first singer of a duet is kept | High | S–M | `CatalogBrowserStage.kt:51,61`, `DesktopCatalogParser.kt:167` |
| 45 | Podcasts | Episodes started from a topic shelf begin at 0:00, and your saved place is then overwritten. A show page lists only the episodes already loaded. **Decided:** show the whole show (feature 33) | High | S for the place, M for the show | `ui/screens/PodcastsStage.kt:216-224,529` |
| 46 | Radio | Only 10 of its 47 channels are asked. The phone asks all. **Decided:** show all 47 (feature 42) | Medium | M | `catalog/RadioCatalog.kt:102`, `host/HostSnapshot.kt:447` |

> **Problem 43 in full.** On a new profile, plays older than 90 days are deleted, and their share of the totals is subtracted too. "Preserve totals after retention" is off.
>
> - **What you decided:** on 23 November you agreed that the chosen limit applies to every account and runs daily (`PLAN.md`, D31). The 90 days themselves were a default nobody chose. The night report of that date says so.
> - **The phone:** its own default is to keep everything. But paired devices share this setting, in both directions. A PC still set to 90 days could pass that on to the phone. I did not trace which side wins at the first pairing.
> - **Decided on 24 December:** the default becomes keeping everything. A PC where any listening-history setting was ever changed, synced or restored has its 90 days stored, and a new default does not touch that (`desktop-data/…/SqliteLibraryRepository.kt:455-462`). The update must handle this, for example by asking once.
> - **What to do now:** set the PC to Forever, and check the same setting on the phone.

**Smaller things**

| # | Page | What happens | Hurt | Work | Proof |
|---|---|---|---|---|---|
| 47 | Search | Suggestions stop once results show. Offline, whole sections vanish without a word | Medium | S | `ui/screens/SearchStage.kt:168-171` |
| 48 | Keyboard and screen readers | Boost, the full player's volume slider and parts of Encore need a mouse. Shuffle never says whether it is on. A screen reader started after Riff probably gets nothing | Medium | S each | `ui/screens/SettingsRedesign.kt:2065`, `ui/shell/PlayerBar.kt:270`, `ScreenReaderBridge.kt:38-51` |
| 49 | Controlling a phone | The Queue button looks usable but is refused, silently | Medium | S | `host/HostContext.kt:1703` |
| 50 | Windows | "Open with Riff" only queues the file. Dropping a YouTube link opens Blend with an error. **Decided:** both just work (feature 5) | Medium | S | `Main.kt:329,618-620` |
| 51 | Settings | Its search knows only 57 fixed names: "bass" or "theme" finds nothing, without saying so | Low | M | `ui/screens/SettingsRedesign.kt:296` |
| 52 | Keyboard | In a list that allows picking, Space marks a song. If a click leaves the row active (**guess**), Space no longer pauses there | Unknown | S | `ui/kit/RiffSelection.kt:111` |

---

## 3. What YouTube Music can give us

- **Seen** means it came back in a real reply on 24 December. **Read about** means documentation or another project's code only.
- Every "seen" row works **signed out**. Rows that need your account say so.
- Names like `Y3_next_song` are the saved replies (section 9 says where).
- How likely something is to break is my judgement.

### One song

| What | Where from (request, field) | Proof | May break | Riff today | What we could do |
|---|---|---|---|---|---|
| **Replay curve**, 100 points | `next` as WEB: `frameworkUpdates.entityBatchUpdate.mutations[*].payload.macroMarkersListEntity` | Seen, `Y3_next_song` | Medium | Keeps only the top point | Draw it on the seek line |
| **Writers, producers, rights line, date** | Same reply: `videoSecondaryInfoRenderer.attributedDescription.content`, when it starts "Provided to YouTube by" | Seen for two songs, `Y3_next_atv`, `Y3_next_atv2`. For two more in another request (`player`, `videoDetails.shortDescription`): "Producer: Shellback", "℗ 2014 Taylor Swift" | Medium | Not used | Real credits, probably without another request. For dates on 1 January, show only the year; they look like placeholders |
| Song credits page | `browse` with `MPTC` + song id | Seen, `Y2_credits_atv`: performer, two writers, producer | Medium | Not used | Second source for credits. Music videos may have none |
| **Track list of a long mix** | Same `next` reply: description links with `startTimeSeconds` | Seen, `Y9_next_hits`: 29 links in a 2 h 20 video | Low | Podcasts only | Song names on the seek line; skip inside a mix |
| Chapters with pictures | `next` as WEB: `multiMarkersPlayerBarRenderer.markersMap[*].value.chapters` | Seen, `Y3_next_podcast` | Medium | Guesses them from the text | Picture chapters |
| **Queue chips**: Popular, Discover, Deep cuts, 1980s… | `next`: `musicQueueRenderer.subHeaderChipCloud` | Seen, 13 chips, `Y2_next`, `Y2_chip_1980s` | Medium | Dropped | Steer the radio |
| **Related**: other performances, similar artists | `next` gives an `MPTR` id, then `browse` | Seen, `Y2_related` | Low | Only fills an empty radio | Live, acoustic and cover versions |
| Station of an artist; mix of a playlist | `RDEM…` id on the artist page; `RDAMPL` + playlist id | Seen, 50 songs each, `Y2_rdem`, `Y2_mix_playlist` | Low | Not used | Real artist radio; radio from a whole playlist |
| Likes, views, year on queue rows | `next`: `longBylineText` | Seen, `Y2_next`: "1.3B views • 6.2M likes" | Medium | Artist and album only | Facts without extra requests |
| Upload date, category, countries | `player`: `microformat` | Seen, `player_song` | Low | Not used | "Not available in your country". It is the upload date, not the release |
| Comments, Top or Newest | `next` with the comments token | Seen, `Y9_com_top`, `Y9_com_new` | High | Not used | Read-only comments |
| Captions, loudness, preview frames | `player` | Read about; signed-out test calls were refused | High | Loudness; frames for episodes | Subtitles. Do not plan on them yet |
| Transcript | `get_transcript` | Two tries, both refused | High | Not used | Nothing |

### Artists, albums, discovery and search

| What | Where from | Proof | May break | Riff today | What we could do |
|---|---|---|---|---|---|
| **Biography, audience, views, subscribers** | `browse` artist: `musicImmersiveHeaderRenderer` | Seen, `Y4_ar1`: "507M monthly audience" | Low | Not shown | A full artist page, no new request |
| **Album text, other versions, "Releases for you"** | `browse` album | Seen, `Y4_al1`, `Y4_al2` | Low | Not shown | A full album page, no new request |
| Every credited artist; explicit mark | Song rows: `flexColumns[1]…runs[*]`, `badges` | Seen: 28 of 59 rows name several, `Y1_playlist` | Low | First artist only; the mark only on artist pages | Each singer a link; an "E" everywhere |
| Whole discography by Popular, Newest or A–Z | `browse` with sort tokens | Seen, `Y4_disc`, `Y4_disc_pop` | Medium | One shelf at a time | One complete list |
| **Search by kind, without end** | `search` with filter `params`, then `continuation` | Seen, 20 more rows, `Y6_c_songs` | Low | One mixed answer | Real results for each pill |
| Spelling | `showingResultsForRenderer.correctedQuery` | Seen, `Y6_miss`: "radiohaed kreep" → "radiohead creep" | Low | Not used | "Showing results for…" |
| Suggestions with pictures and plays | `music/get_search_suggestions` | Seen, 5 rows, `Y6_sug` | Low | Shows 3 | Richer suggestions |
| Songs by a line of lyrics | `search` | Seen once, `Y6_lyric` | Low | Works, not mentioned | Tell people |
| **Charts by country** | `browse FEmusic_charts` with `formData.selectedValues:["US"]` | Seen for the US, India and Japan | Medium | Country not sent | A picker that works |
| **Top 100 with arrows** | The chart playlists, `VLPL4fGSI1pDJn…` | Seen, `Y5_chartpl` | Medium | Arrows dropped | Real ranked lists |
| Explore in one request | `browse FEmusic_explore` | Seen, `Y5_explore`: 24 albums, 48 moods, 20 trending songs, 24 videos | Low | Two requests, no trending | Faster Search page |
| All new albums and videos | `FEmusic_new_releases_albums`, `…_videos` | Seen, 138 and 100; they follow your location | Low | A short shelf | A New music page |
| Related playlists | `continuation` under a playlist | Seen, 10, `Y10_plrel` | Low | Not used | "More like this list" |

### Podcasts, live and your account

| What | Where from | Proof | May break | Riff today | What we could do |
|---|---|---|---|---|---|
| **A whole show**, own text, four orders | `browse` show | Seen; one order returned 100 episodes, `Y1_show_popular` | Low | Loaded episodes only | A real show page |
| Popular shows; top 200 episodes | `FEmusic_non_music_audio`, `FEmusic_top_non_music_audio_episodes` | Seen, `Y8_nonmusic`, `Y5_topeps` | Medium | Not used | "Popular now" |
| Live listeners; on air since | `updated_metadata`; `next`: `dateText` | Seen on two stations, `Y8_meta`, `Y8_next_lofi` | Medium | An older number | A number that moves |
| Song now playing on a 24/7 stream | – | Looked for, not found | – | – | Do not promise it |
| Your history from all devices | `FEmusic_history` | **Account needed.** Read about | Medium | Riff's own plays only | An account tab in History |
| Subscriptions, saved shows, uploads | `FEmusic_library_corpus_artists`, `…non_music_audio_list`, `…privately_owned_tracks` | **Account needed.** Read about | Medium | None; the phone reads saved shows | Missing Library parts |
| Reporting plays | `registerPlayback` in the YouTube library Riff ships | **Account needed.** The call exists; its effect is a guess | Medium | Never reports | Riff plays count in history and Recap. Writes to your account |
| Playlist order, text, picture | `browse/edit_playlist` | **Account needed.** Read about | Medium | Order written, no button | Fuller playlist editing |

### Sources outside YouTube

| Source | What it adds | Answered without a key? | Use it for |
|---|---|---|---|
| MusicBrainz (already used) | Labels, countries, samples and covers of a song. Riff reads writers, album and dates | Yes, at most 1 request a second | "Samples and covers", each playable. First compare song length: today a different version can win (`catalog/SongBackground.kt:82-85`) |
| Cover Art Archive | Back covers and booklets | Not called; MusicBrainz lists the images | A booklet viewer (F59). **Allowed** |
| SponsorBlock | Non-music parts of videos | Yes, `Y10_sb` | Skipping spoken intros (F58). It would learn which video you play. **Allowed**, once its terms are read |
| radio-browser.info | 70,678 real radio stations | Yes | A big bet: some stations use unencrypted addresses, which Riff refuses. **Allowed** (F57), once its terms are read |
| ListenBrainz, Wikidata | Top songs, band members | Could not be tested here | Later |

### A newer version of the YouTube library?

Riff for Windows uses innertubex 0.11.2, the phone 0.13.2; the newest I looked at is 0.14.0. A newer one brings support for brand accounts, better recovery when a stream breaks, and calls for *writing* comments. It could change how Riff chooses streams, so playback would need testing again, and it expects newer build tools. None of the small improvements need it. (Read from its files and change list; nothing was compiled.)

**Decided:** upgrade now, before anything else. The version is still to be chosen while doing it. I would start with the phone's 0.13.2, because Riff already plays music with it there.

---

## 4. Three design directions

> **Decided on 24 December: none of them.** After seeing drawings of A, B, C and my mix, you kept the current design. This section stays as a record of what was considered. Four parts live on inside today's look: the Queue button with linked names, the Ctrl+K box, the replay curve and credits.

Three agents each worked out one direction. The sketches show a 1366×768 window, and the song counts are calculated.

```
A. FINISH IT                    B. THE DECK                     C. KEYBOARD FIRST
+----------------------------+  +----------------------------+  +------+--------------+------+
|     Good evening  [Sign in]|  | Home Library ... [ Search ]|  | Home | [Find or do] | Queue|
| (o) Speed dial | Mixes     |  +----------------------------+  | Lib  |              | Lyric|
| (o) [][][]     | [ ][ ][ ] |  | covers  covers  covers     |  |------| cover  Title | About|
| (o) [][][]     | [ ][ ][ ] |  |  \_ album unfolds here     |  | Gym  | 1 song       |------|
| (o) Quick picks    < >     |  +======= pull up / down =====+  | Focus| 2 song       | next |
| (o) song   song   song     |  | art | replay curve | next  |  | Liked| 3 song       | next |
+----------------------------+  |     | lyrics credits ...   |  +------+--------------+------+
| player bar + Queue         |  +----------------------------+  | player bar, edge to edge   |
+----------------------------+                                  +----------------------------+
```

| | **A. Finish it** (refined) | **B. The deck** (bolder) | **C. Speed and keyboard first** |
|---|---|---|---|
| Idea | Same look and pages; every part finished and equal | The player is a drawer with three heights; music's story sits in it | Three columns, and one box that finds and does everything |
| Sidebar | The same five buttons, with hints. "Sign in" in words. Right-click Library for Downloads, This PC, History, Encore | None. One line on top holds pages, search and account. Playlists in a tray | A real sidebar: pages, then all your playlists. Folds to icons |
| Home | Greeting and title on one line, so Quick picks start on the first screen. Arrows on every shelf | Starts with "pick up where you were". Covers unfold in place | Speed dial and Quick picks on top. Tilted covers become flat |
| Album page | Cover a third of the width. About 10 songs visible, 8 today | Unfolds under its shelf, songs in two columns, about 12 visible | Small cover in a coloured header, one-line rows, about 11 visible |
| Search | Results at once. Each pill asks YouTube. "Did you mean" | Results drop down from the top line; Enter fills the page | Ctrl+K for quick jobs; "See all results" opens the full page |
| Player bar | Adds a Queue button and linked names | Pull it up to half height | Queue and lyrics buttons open and close the panel |
| Full player | As today, but lyrics and queue can both be open. Sleep, speed and equalizer one step closer | Artwork, lyrics and story side by side; the top line stays usable. Replay curve as seek line | Large cover left, lyrics and queue together on the right. Still background; the turntable becomes a choice |
| Right-click menu | One menu, same order everywhere. Actions that cannot work are left out | The same, plus "Show story" for a song you are not playing | The same, with the key beside each action |
| Pointing at things | A flat, light tint; names underline | Covers darken and offer Play and Unfold | Play and Like appear in places kept free for them |
| Dragging | Songs to the bar, the queue or a small playlist list | Songs and albums to the queue or the playlist tray, which slides out | Songs and albums onto any playlist in the sidebar, or an exact place in the queue |
| Keyboard | Arrows, Enter, letters for actions, Ctrl+Z | Arrows; left and right fold and unfold | Everything, with every key shown |
| Its limit | You still cannot browse with the queue open | Height: half open, the page keeps about 370 of 768 | It could look like every other player |

### What the critics said

| | First-time user | Engineer worried about speed |
|---|---|---|
| **A** | Best first minute, clearest sign-in. Fails at "lyrics while browsing" | Lowest risk, slightly less to draw |
| **B** | "I'd show a friend, then stop using on this laptop." Loved credits and the replay curve; disliked albums unfolding | Highest risk. An unfolding album needs a new way to store pages, and Back would not know about it |
| **C** | Won four of six everyday jobs. Danger: dull | Medium risk. Opening the panel changes the width of the page, which costs one heavy moment each time |
| **On the side panel** | "The biggest gain here" | Build a trial late, keep it only if it is fast enough |
| **Would keep using or build** | **C**, but starting with A's shared parts and Home | **A** as the foundation, C's box and keys, B's replay curve |

They disagree about the winner. They agree on the parts: A's shared row and menu first, C's box, B's replay curve, and no unfolding albums.

The engineer also corrected the designers. Removing "glass" saves almost nothing, because it is already a flat fill. The real saving is the full player's moving background, which needs no redesign.

### What I recommended (not chosen)

**A as the base, the best of C on top, and two ideas from B.**

1. **From A:** the shared row, menu and links, working controls, its Home (your tilted mix covers stay), and "Sign in" in words.
2. **From C:** the Ctrl+K box, keys for everything, playlists in the sidebar, and the side panel **as a trial**. It stays only if it opens without a visible hitch (no frame over 33 ms) and pages still scroll smoothly beside open lyrics (under 17 ms). If not, it floats over the page instead.
3. **From B:** the replay curve on the seek line, and credits and other versions beside the lyrics.
4. **Album cover:** 160–200 wide on a laptop, large on a big screen.
5. **Leave their look alone:** Radio's building, the Podcasts stage, Encore and the turntable. They are why Riff does not look like the others. Only faults inside them get fixed.

**Locked decisions it would have changed**

| Locked today | Change | Why | Your decision |
|---|---|---|---|
| Player bar "kept as it is" | Queue button, linked names | The queue is two clicks away | **Yes** |
| No side column | A panel you open yourself; it never opens by itself | The user critic's most wanted part | No |
| Five buttons in the sidebar | Playlists join them | One click away, and a place to drop songs | No |
| Album and playlist cover 900 wide | Smaller on laptops | More songs | No |
| Library starts as drifting covers | Starts as a list; the covers stay one click away | Finding things | No |
| Search pills jump to a shelf (locked 7 December) | They ask YouTube for more of that kind | A mixed answer holds only a few of each | **Yes** |

### Your interaction ideas, judged

You have decided on all ten.

| Idea | My verdict | Why | Your decision |
|---|---|---|---|
| Command box on Ctrl+K | **Yes**, after search is fast | Cheap, since the list of shortcuts already exists. New users will use it only as search | **Yes** |
| Dragging songs anywhere sensible | **Yes** | People try it on day one. Needs the shared row first | **Yes**, with the shared row, but not onto the sidebar |
| Selecting several everywhere | **Yes, early** | The logic is written; it needs the shared row and a visible mark | **Yes**, with the shared row |
| Side panel that stays open | **Yes, as a trial** | The biggest gain and the biggest risk | No |
| Previews on hover | **No** | Surprise sound annoys. Resting on a song already prepares it silently; do the same for pages | No |
| Faster queue editing | **Yes** | Right-click, Delete, Alt+Up and Down, several at once | **Yes**, with the shared row |
| Undo for everything | **In steps**, first a replaced queue | Account changes can fail to undo; those on this PC cannot | **Yes**: a replaced queue first, then a cleared history and "Not interested" |
| A full keyboard path | **Yes**, with the shared row | Some people cannot use a mouse | **Yes**, song lists with the shared row, the rest as problem 48 |
| Opening things in place | **No** | The most expensive idea, and the user critic disliked it | No, with direction B |
| Remembering where I was | **Yes** | Scrolling is already remembered. Add filters, sorting, and the last page after a restart | **Yes** |

---

## 5. Features, ranked

59 features, without repeats, best value for the work first within each group. ◆ means it writes to your YouTube account and needs your permission. "Seen" and "read about" mean the same as in section 3. "Stored" means already on this PC.

**Every feature below is a yes, except 51 and 52.** Some yeses wait for something first:

| | Features |
|---|---|
| **Yes** | All of 1 to 50, and 53 to 59 |
| **No** | 51 (side panel), 52 (playlists in the sidebar) |
| **Yes, once its terms are read and allow it** | 57 (world radio), 58 (skip the talking) |
| **Yes, once you have tested it signed in** | 44 (order in account playlists; lists on this PC need no test), 50 (full history) |
| **Yes, once a small trial shows it works** | 6 (does DJ order still work?), 26 (credits, on 20 songs), 47 (on 20 artists), 48 (finding unavailable songs), 56 (does MusicBrainz know enough songs?) |

If a trial or the terms say no, leave that feature out and say so. A half-working one is worse than none.

### Quick wins (small)

| # | What you would see and do | Data | Risk | If data is missing | Riff today |
|---|---|---|---|---|---|
| 1 | **Living artist page.** Biography, audience, subscribers; Radio plays the artist's own station | Seen, `Y4_ar1`, `Y2_rdem` | Low | Empty parts hidden | About block drawn, never filled (`ui/screens/ArtistPage.kt:434`) |
| 2 | **Album extras.** Album text, a switch between editions, more records below | Seen, `Y4_al1` | Low | Parts hidden | Places exist, never filled |
| 3 | **Your history with this song.** "History in Encore" opens a card: first heard, plays, bars per month | Stored | Low. Weak until totals are kept | "Not played yet" | Written, never shown (`host/HostContext.kt:249`). The menu item opens the general History page |
| 4 | **Loved, then stopped.** A row of favourites not played for 60 days | Stored | Low | Row hidden | Written, never called (`desktop-data/…/EncoreRepository.kt:547`) |
| 5 | **Files and links just play.** Double-click a file: it plays. Drop a YouTube link: it opens | None needed | Low | Says why it failed | Problem 50 |
| 6 | **DJ order.** A button in the queue sorts it Steady, Build up or Wind down, with preview and Undo | Tempo and key of local and downloaded songs | Low. Must be tried first | "0 of 20 measured" | Finished in November, then lost its button (`host/DjController.kt:58`) |
| 7 | **Tempo for songs you only streamed**, so DJ order works for them too | Stored for songs that loaded fully | Tempo can be half or double | Song keeps its place | Measured, but DJ order ignores it |
| 8 | **Radio from a playlist.** "Start radio" for a whole online playlist | Seen, `Y2_mix_playlist` | Low | Action left out | Only from one song |
| 9 | **Spelling line.** "Showing results for *radiohead creep*. Search instead for…" | Seen, `Y6_miss` | Low | No line | No |
| 10 | **Point to see.** Point at the seek line: time and lyric line, without dragging | Loaded lyrics | Low | Time only | Only while dragging |
| 11 | **Save the queue as a playlist** | Stored | Low | – | The command exists, not offered in the queue |
| 12 | **Forgotten downloads.** "2 GB not played for 3 months." Tick, remove, undo | Stored | Needs totals kept | Unknown songs never suggested | Only remove one or all |
| 13 | **Fair shuffle.** Songs you have not heard lately come first | Stored | Low | Plain shuffle | Plain random |
| 14 | **Resume long mixes** where you stopped, like podcasts | One new small table | Low | Starts at 0:00 | Podcasts only |
| 15 | **Number keys** 1–9 jump through the song | None needed | Must be off while typing | – | No |
| 16 | **Copy lyrics as text**, one line or all | Loaded lyrics | Low | – | Copies only a picture |
| 17 | **Find in lyrics.** Ctrl+F, type a word, jump there | Loaded lyrics | Ctrl+F means Search elsewhere | Untimed lyrics only scroll | No |
| 18 | **Follow Windows' animation switch** until you choose | Windows | Low | Riff's own setting | Ignored |
| 19 | **Weekly goal that lasts** | One setting | Low | Off | Forgotten when you leave Encore |
| 20 | **Surprise me.** One button starts a random mood playlist | Seen, 48 moods | Low | Tries the next | No |
| 21 | **Save a playlist to a file** (M3U, CSV) | Stored | Low | Songs without a file are named | Import only |
| 22 | **Live listeners that move**, and "On air since August" | Seen, `Y8_meta` | Medium | Old number | Old number |
| 23 | **Send to phone** from every page | Wi-Fi link | Phone must be on | Left out | Albums, playlists and player only |

### Worth building (medium)

| # | What you would see and do | Data | Risk | If data is missing | Riff today |
|---|---|---|---|---|---|
| 24 | **Bring back my queue.** After a click replaces it: "Queue replaced · Undo". Keeping the last five is my addition | Stored | Old songs may be gone | – | No |
| 25 | **Replay curve on the seek line.** Point at it and a low curve rises, showing the parts people replay | Seen, already downloaded | YouTube may change it | Plain line | Only a mark at the top point |
| 26 | **Real credits.** "About this song" opens with writers, producers, rights line and year. Click a name to search it | Seen; try on 20 songs first | The text must be read carefully | Credits page, then MusicBrainz | MusicBrainz writers only |
| 27 | **Steer the radio.** Popular, Discover, Deep cuts, 1980s above what comes next | Seen, `Y2_next` | Chips differ per song | No chips | Only "New batch" |
| 28 | **Command box** on Ctrl+K: find, play, and orders such as "sleep 30" | None needed | Late results must not move the marked line | Local results only | Opens Search |
| 29 | **Search that goes on.** Pick Albums and keep scrolling | Seen, `Y6_c_songs` | Replaces your choice of 7 December | Today's answer | Pills only jump |
| 30 | **Play from any cover** on Browse, Search, See all and Library | Album songs, one request | Short wait | "Could not load", Retry | Songs only |
| 31 | **Charts that work.** About 70 countries, Top 100 with arrows, Play all | Seen, `Y5_chartpl` | YouTube reshapes this page | List hidden, Retry | Problem 29 |
| 32 | **Taskbar buttons.** Previous, play, next, like when you point at Riff's icon | None needed | Fixed once added | Grey | No |
| 33 | **Whole podcast show.** Every episode, own text, Latest, Oldest or Popular | Seen, `Y1_podshow` | Low | Today's episodes | Problem 45 |
| 34 | **Every singer a link, and an "E" mark** | Seen, `Y1_playlist` | Low | Blank | First singer only; "E" on artist pages |
| 35 | **Keep this playlist downloaded.** New songs download by themselves | Playlist and downloads | Disk space; ask for a limit | Waits offline | "Download all" once |
| 36 | **Watched folders.** Cards as in the locked design, with scan again, stop watching, show in Explorer | Stored | Must never delete files | Says the drive is missing | Problem 40 |
| 37 | **Songs inside a long mix.** Names on the seek line; Next goes to the next song in it | Seen, `Y9_next_hits` | Sloppy uploader text | Plain line | Podcasts only |
| 38 | **Other versions.** Live, acoustic, covers, ready to play | Seen, `Y2_related` | One request, when opened | Hidden | No |
| 39 | **Whole discography**, by Popular or Newest | Seen, `Y4_disc_pop` | Sorting may change | Sorts what is loaded | One shelf at a time |
| 40 | **Carry on, complete.** All half-heard episodes with picture and time left | Needs title and picture stored | Old records lack them | Name only | Three at most |
| 41 | **Follow shows on this PC**, newest episodes first. No alerts | Shows seen; list stored here | One request per show | Last saved copy | Slot exists, never filled |
| 42 | **All 47 radio stations**, lighting up one by one | Riff's own list | More to draw; measure | "Could not check" instead of "off air" | Asks 10 |
| 43 | **New music page.** Albums, EPs, singles, videos | Seen, 138 and 100 | Follows your location | Short shelf | Short shelf |
| 44 | **Drag to reorder playlists** ◆ for account lists | Stored; account order not proven | Account order may fail | No handle | Local lists by menu; account order written, no button (`host/AccountWriteController.kt:40`) |
| 45 | **Jump list and start with Windows** (off by default) | None needed | Uninstalling must clean up | – | No |
| 46 | **Loop a part.** Shift-drag on the seek line; it repeats until Esc | None needed | A small gap at the jump | – | No |
| 47 | **New to you by this artist.** "You know 14 songs. Play the ones you don't." | Station seen; plays stored | One song can have several ids; test on 20 artists | Hidden | Only the opposite |
| 48 | **Playlist check-up.** "3 repeats, 2 unavailable." You decide on each ◆ for account lists | Repeats stored; unavailable not proven | Never removes alone | Repeats only | No |
| 49 | **Open a day** in Encore's calendar: its songs, Play, Save | Stored | Low | "Nothing played" | Only outlines the day |
| 50 | **Your account's full history** as a tab | Read about | Not proven | Says so | Shows Riff's own plays |

### Big bets (large, or a decision first)

| # | What you would see and do | Data | Risk | If data is missing | Riff today |
|---|---|---|---|---|---|
| 51 | **Not chosen. Side panel**: queue, lyrics and song details beside every page | None needed | Speed; the page changes width | – | Removed in November |
| 52 | **Not chosen. Playlists in the sidebar, and drag songs onto them** ◆ for account lists | Stored, account | Many pages to change | – | No |
| 53 | **Smart playlists.** "Played 5+ times, not this month, over 120 beats a minute"; they refresh themselves | Stored | Needs totals kept; tempo can be wrong | Says how many songs lack a tempo | Fixed mixes only |
| 54 | **Tell YouTube what I play** ◆, a switch that is on at first (medium work) | Read about | Can change recommendations, also for people who only update. I suggest a one-time notice, and sending nothing while listening history is off | Skips that play | Never reported |
| 55 | **Year in review** as picture cards | Stored | Needs months of plays | Hidden below a set amount | No |
| 56 | **Song family tree.** What it samples, who covered it, each playable | MusicBrainz, seen for one song | Wrong matches; needs the length check | Hidden | No |
| 57 | **World radio.** Real stations by country and genre | Seen: the list only, not playing | Dead stations; terms not checked | "Not answering" | No |
| 58 | **Skip the talking** in music videos (medium work) | SponsorBlock, seen, `Y10_sb` | It learns which video you play; terms not read | Plays everything | No |
| 59 | **Album booklet.** Back cover and pages, in a viewer (medium work) | Cover Art Archive, read about | Many albums will have none; needs the right album matched | Hidden | No |

**Considered and left out:** Return YouTube Dislike (estimates), live chat (almost empty when signed out), taste profile (cannot show your earlier picks).

---

## 6. What to remove or simplify

**Decided: all of it goes.** Captions can return once they really work.

| Remove or merge | Why |
|---|---|
| The old player pages (`NowPlayingStage`, `PlayerDeck`) | Their page no longer opens. First check that a saved history cannot lead there |
| "Show visualizer" | Does nothing |
| Captions button | Until captions work |
| The striped "Preview" on top of Look, and the stored glass strength and frost values | Left over from glass. Keep the one behind "High-contrast controls" |
| Playlist sorts Newest, Oldest, Top voted | Always grey; no data behind them |
| This PC › Albums: "Artist" and "Title" | Both only reverse the same list |
| Kind pills on mood pages | Always empty; YouTube sends none |
| Second "Search suggestions" switch; second "Audio output" | Repeats |
| "Calm" and "Reduce motion"; the two silence switches | One choice each: System / On / Off, and Off / Ends / Everywhere |
| Riff's own mixes shown twice on Home | Happens when YouTube sends no mixes |
| The film strip in Podcasts | Repeats the same cover. The stage around it stays |
| About 680 unused design values, after the compiler confirms | Nothing on screen changes |

One small design system would do: 9 text sizes, 6 spaces, 5 corners, 3 row heights, 5 cover sizes and 4 icon sizes, in about six files. Radio, the turntable and Encore keep their own.

---

## 7. Order of work

This order follows your decisions and has a place for all 57 features. Each step is useful by itself, and you can stop after any of them. P means problem, F means feature. Every item in it is a yes.

| Step | What | Watch out for |
|---|---|---|
| 1. YouTube library | Upgrade it and test playback again: first song, long listening, signed in and out, live, downloads | It expects newer build tools. Nothing else should change in the same step |
| 2. Trust | Keep history (P43). Misleading controls (P31–33), and Charts asking for the right country (part of P29). One "Play next" (P34). Playlists on YouTube Music and marked ones from this PC (P37). Queue button, linked title and artist in the player bar, real toggles (P23, part of P21). Undo for a replaced queue (F24, part of P28). Files and links just play (F5, P50). A mark on picked songs (P22). Removals from section 6. Also P36, 38, 39, 42, 48, 49 and the lost place in episodes (part of P45) | A stored 90 days. Every month history is kept helps steps 9, 10, 11 and 14. The phone still says "Add to queue"; your decision was about Windows |
| 3. Speed | Search results at once (P1), then P2, 3, 6 and 7. Player background and playing bars (P8, 10). Then **measure**, including the slow start (P5) | Search must be fast before the command box |
| 4. Artist, album and Encore | Artist and album pages (P44, F1, F2), whole discography (F39). Encore: history with this song, loved then stopped, a goal that lasts (F3, 4, 19) | Most of it already arrives or is already written |
| 5. Search and command box | Pills that ask YouTube, with music videos under Videos (F29, P30). Spelling line (F9). Ctrl+K box (F28). Suggestions (P47) | "All" keeps today's page |
| 6. One song row and menu, in today's look | First the menu, with Send to phone and Radio from a playlist (F23, F8). Then the row, with links, picking, dragging and keys (P15, 21, 24, 25, 27), every singer and the "E" mark (F34). Play from covers (F30, P26), the full Charts page (F31, rest of P29). Also Play in Library (P35), one set of loading and error messages (P4, 17) and the rest of Undo (P28) | Search, Browse and Charts first, the queue last. Build nothing with its own song row before this step |
| 7. The player | Seek line: replay curve, point to see, number keys, loop a part, songs inside a long mix (F25, 10, 15, 46, 37). Resume long mixes (F14). Credits, other versions, copy and find in lyrics (F26, 38, 16, 17). The Space key (P52), after checking that the fault is real | Design the seek line once, for all five. Number keys and Ctrl+F must not clash with typing or Search |
| 8. Your account | Tell YouTube (F54), moving songs (F44), full history (F50) | You test these. Moving songs in one throwaway playlist only |
| 9. Queue and new music | DJ order, also for streamed songs (F6, 7). Fair shuffle (F13). Steer the radio (F27), Surprise me (F20), New music page (F43), new to you by this artist (F47) | Try DJ order first. No alerts for new music |
| 10. Playlists and Library | Open a day in Encore, to play or save it (F49). Save the queue as a playlist (F11), save to a file (F21), check-up (F48), smart playlists (F53). Search and sort in Library (P41) | The check-up on account playlists comes after step 8. It never removes a song by itself |
| 11. Files, downloads and Windows | Watched folders (F36, P40), keep a playlist downloaded (F35), forgotten downloads (F12). Taskbar buttons (F32), jump list and start with Windows (F45) | Watched folders must never delete files. Ask for a space limit |
| 12. Podcasts and radio | Whole show (F33, rest of P45), Carry on (F40), follow shows (F41). All 47 stations (F42, P46), live listeners (F22) | Measure the Radio page before and after |
| 13. New services | Album booklet (F59). Then read the terms of SponsorBlock (F58) and radio-browser (F57) | Stop if the terms do not allow it. F58 uses the seek line of step 7 |
| 14. Last | Song family tree (F56), year in review (F55) | Try the family tree on 20 songs first. The year in review needs months of history |
| Any time | Follow Windows' animation switch (F18, part of P11). Arrows on Home's shelves (P16), motion, tidying and contrast (rest of P11, P9, 12–14, 18, 19), Settings search (P51). Remember where you were: filters, sorting and the last page after a restart (section 4) | One set of sizes and colours (P18) touches many places, so do it in small steps |

**The large pieces** are the shared song row (step 6), smart playlists (10), the family tree and year in review (14), and one set of sizes and colours (any time). Most of the rest is small or medium each, but together it is far more work than the five pieces in section 1.

Not planned, by your decision: the side panel (P20, F51), playlists in the sidebar (F52), a smaller album cover (the other half of P16) and Library opening as a list (the other half of P41).

**What will break along the way** (approximate): of about 2,180 desktop tests, some 1,760 do not touch the interface. About 160 check positions or pixels and will need changes. The test that forbids a side column stays right (`WorkspaceLayoutTest.kt:11`).

**What must be measured, and how:**

- **Whether a small change redraws the whole window.** Much depends on this. Extend `docs/desktop/measurements/page-gpu-2026-12-23.kt.txt`.
- **The slow start:** the app's own start-up log (`RIFF_STARTUP_TRACE`), step by step.
- **The full player and a playlist** for 60 seconds each, with the background and the bars on and off.
- **Search:** from Enter to YouTube's answer, and to the list on screen.
- **Library** with 300 or more items: dragging for 5 seconds.
- **Scrolling** on long pages (`RIFF_SCROLL_PROBE=1`).

---

## 8. Your decisions

All made on 24 December 2026, 19 to 21 in a second round and 22 to 24 after that. No feature, repair or idea is open. The decisions say what you want, not when to start.

| # | About | Your decision | Replaces |
|---|---|---|---|
| 1 | Listening history | Kept for good, unless someone chooses less | The 90-day default |
| 2 | Direction | The current design stays | My mix |
| 3 | Queue and lyrics beside the page | No, follows from 2 | – |
| 4 | Player bar | Gets a Queue button. The title opens the album, the artist's name the artist. Nothing else changes | Part of the lock |
| 5 | Queue actions | One action, "Play next". The song always goes right after the one playing | "Add to queue" |
| 6 | Search pills | They ask YouTube for more of that kind. "All" keeps today's page | The lock of 7 December |
| 7 | Clicking a song | Still replaces the queue, now with Undo | – |
| 8 | New playlists, signed in | Always made on YouTube Music | Made on this PC |
| 9 | Playlists only on this PC | Shown beside the account's, marked "On this PC" | Your choice of 11 December |
| 10 | Smaller cover on laptops | No, follows from 2 | – |
| 11 | Library starting as a list | No, follows from 2 | – |
| 12 | Playlists in the sidebar | No, follows from 2 | – |
| 13 | Telling YouTube what you play | A switch, on at first | Never reported |
| 14 | Signed-in tests | You do them, with moving songs in one throwaway playlist only | – |
| 15 | Additions inside today's look | Artist and album pages, replay curve, credits, Ctrl+K box | – |
| 16 | Outside services | Cover Art Archive, SponsorBlock and radio-browser are allowed | – |
| 17 | Removals in section 6 | All of them | – |
| 18 | YouTube library | Upgrade now, before anything else | – |
| 19 | One song row and one menu for all pages | Yes, in today's look, page by page | About thirteen private rows |
| 20 | The features that were still open: 3–23, 27, 30–43, 45–49, 53, 55, 56 | Yes to all of them | – |
| 21 | The features allowed or left for a test: 44, 50, 57, 58, 59 | Yes. 44 and 50 after your test, 57 and 58 after their terms are read | – |
| 22 | The repairs never asked about before: problems 2–4, 6–14, 17–19, 35, 36, 38, 39, 42, 47–49, 51, 52, and the open parts of 16, 28, 41 and 45 | Yes to all of them | – |
| 23 | Remembering where you were | Yes: filters, sorting and the last page come back after a restart | – |
| 24 | Previews when you point at a song | No | – |

**What two of them mean in use**

- **Play next (5):** songs added one by one play in reverse, the last one first. Songs picked together should keep their order; that part is my reading.
- **No, follows from 2 (3, 10, 11, 12):** you were told that keeping the design settles these, and did not object. Say so if you meant otherwise.

---

## 9. What was not checked, and how sure I am

**Not checked**

- **The app was never opened.** How things look comes from code and from the pictures of the locked design. Nothing here describes how it feels.
- **No new speed measurements.** A full library, a signed-in account, long lists, scrolling and opening the player are still unmeasured.
- **Nothing signed in was tried.** Everything about your account comes from code and documentation.
- **One place, mostly English.** Other countries and languages may get different replies.
- **How often credits, chapters and replay curves are missing.** Credits were seen for four recordings by two artists, and only two of them in the reply Riff already downloads.
- **Captions, loudness and preview frames.** YouTube refused the signed-out test calls, and that was respected.
- **Whether DJ order still works** when opened.
- **Screen readers.** You ruled out more checks there, so I only say what the code does.
- **Other players** were read about on their pages and forums, not tried. For Tidal, Deezer, foobar2000 and Plexamp nothing useful was found.
- **ListenBrainz and Wikidata** could not be reached (a certificate error on this computer).

**How sure I am**

| Conclusion | How sure | Because |
|---|---|---|
| The misleading controls and lost data (problems 29–46) | Very sure what the code does; not tried with a real account | Read in the code, and the YouTube half seen in real replies |
| Plays are deleted after 90 days on a new profile | Very | Read in the code. Your own setting may differ |
| The unused YouTube data exists | Very | Seen in saved replies |
| It will keep existing | Not very | YouTube changes without notice; the charts page already has |
| Search will feel much faster | Fairly | The waiting is certain; its length was not measured |
| The moving background is the costliest drawing | Guess | Never measured |
| The library upgrade goes smoothly | Unknown | Nothing was compiled or tried |
| Telling YouTube what you play works | Unknown | The call exists in the library; it was never tried |

**How this was made.** 35 agents searched, proposed and criticised, and two more checked this report: one against the code and the replies, one reading it as you. I checked the important claims myself and corrected what the two found. 144 slow, signed-out, read-only requests were made, most of them to YouTube, which never answered with a captcha or a block.

The replies and notes are in `C:\Users\DELL\AppData\Local\Temp\claude\s\318628949165\scratchpad` (folders `samples`, `findings` and `designs`, which holds the drawings). Windows may clear that folder, so copy it if you want to keep it.

---

## 10. Build log

25 December 2026, on the branch `feature/desktop-revamp`. Nothing was pushed or published, nothing was written to your YouTube account, and no sound was played.

### Where each step stands

| Step | State | Left out, or different from the plan |
|---|---|---|
| 1. YouTube library | Done: 0.13.2 | Playback signed in, long listening and downloads need your ears |
| 2. Trust | Done | A PC with 90 days stored asks once and deletes nothing until you answer |
| 3. Speed | Written, gain **not proven** | Figures below. Nothing was measured in the open app |
| 4. Artist, album, Encore | Done | – |
| 5. Search and command box | Done | – |
| 6. One song row and menu | Done | Each page keeps its own columns; what a row does is shared |
| 7. The player | Done | – |
| 8. Your account | Written, **not proven** | Telling YouTube, moving songs and full history were never tried signed in |
| 9. Queue and new music | Done | DJ order was not listened to |
| 10. Playlists and Library | Done | – |
| 11. Files, downloads, Windows | Done, partly unproven | Taskbar buttons, jump list, starting with Windows and the installer step were not tried |
| 12. Podcasts and radio | Done | – |
| 13. New services | Done | Terms of SponsorBlock, radio-browser and the Cover Art Archive were read and allow this use. Skipping talk is off until you turn it on |
| 14. Family tree, year in pictures | Done | See the two notes below |
| Any time | Mostly done | See "Not done" |

### Trials the plan asked for

- **New to you by this artist (F47):** the song lists of 20 artists, 1,955 songs. 227 were the same song again under another id, and the title check caught them. Two got past it: a bonus-track remix and a live medley.
- **Song family (F56):** links are right where MusicBrainz has them ("Hung Up" samples ABBA, "Hurt" was first by Nine Inch Nails). Many covers are by unknown singers and are not on YouTube Music, so those are left out of what can be played. **Who sang a song first is worked out, not looked up:** the singer with clearly the most recordings that are not covers.
- **Playlist check-up (F48) and credits (F26):** both trials passed.
- **World radio (F57):** 16 of 16 stations gave sound data, the first after 0.4 to 2.6 seconds.
- **Skip talking (F58):** 8 of 10 popular music videos had marks.
- **Album booklet (F59):** pages exist for well-known albums (Abbey Road has 11), and for many others there are none. Then the button does not appear.

### The smaller repairs

- Cleared listening history, a song marked "Not interested" and a song or artist put on Never play can be taken back from the notice.
- Home's shelves have arrows when more cards exist than fit.
- Settings is found by other words too ("bass", "theme", "startup"), and says so when nothing matches.
- Animated covers stop when animations are off.
- Rows ease in and out under the pointer. Rows on Downloads slide up when one is removed.
- Small grey words on albums and playlists are a little brighter and the lightest page colours a little deeper, for a contrast of 4.5:1 (calculated).
- A new middle cover in Library no longer rebuilds all the others.
- Podcasts and Radio no longer show technical words when they fail, and more pages show the same grey rows while loading.
- 545 sizes and colours that nothing used were removed.

### Not done

- **Tilted covers on Podcasts (P12):** whether it costs anything can only be seen in the open app, so it was left alone.
- **Rows sliding in playlists (part of P14):** it would clash with dragging a song to a new place.
- **One set of sizes and colours (P18):** only the unused ones are gone. The many near-equal ones remain.
- **The pull request check** (`verify.py --lane pr`) was not run. The full Windows suites were, see below.

### Speed, measured without a window

| What | 23 December | 25 December |
|---|---|---|
| Drawing Home once, at best | 3 ms | 2.8 ms |
| Drawing Radio once, at best | 10 ms | 9.4 ms |
| Drawing Podcasts once, at best | 15 to 16 ms | 14.4 ms |
| Drawing Library once, at best | 8 ms | 8.0 ms |
| Drawings asked for in one second at rest, on those four pages | – | 0 |
| Start until Home's first picture, 3 runs | – | 3.4 to 3.6 s |
| Search, signed out, until YouTube's results are read | – | 826 ms in the middle of 10, slowest 2.1 s |

The new features did not make these pages slower to draw. Whether Riff feels faster is **not proven**: the start in the real window (7.1 s before), the full player and a playlist for 60 seconds, dragging in a large Library, and scrolling long pages all need the open app.

### Full Windows tests, 25 December

All 2,206 tests of the app and 147 of the library, without sound and internet, with phone sync only inside this computer. In the last full run all but two passed. Those two depended on timing in the test itself; both were put right and passed again (36 of 36 and 3 of 3 times). Nothing in the app changed after that run.

- **Fixed in the app:** Encore's first opening with 100,000 plays. It took 314 to 337 ms and may take 300; before this work it was 323 to 359. Now 245 to 284 ms on a cool laptop. Right after heavy work it was still over (334 and 343 ms), so this limit is **not safely met**.
- **Fixed in the app:** a command sent to the sound mixer just as it closes got no answer for 35 seconds. In the tests this hung Riff after the audio device went away. In the real app the window does not wait for it. 1,091 tries without a hang since.
- **Fixed in the tests:** five checks expected the old words, the two old silence switches, or bars that move with every picture. Two more depended on luck in their timing. The one for saving 400 synced records now runs ten rounds instead of three, with the same limit of 150 ms: it settles at 86 to 112 ms.
- **Not run:** the tests that play sound, those of the native audio part and file formats (their tools and sample files are not on this laptop), and announcing Riff on the Wi-Fi network.

### What the revamp broke, put back on 25 December

You found that Settings could not be reached from the round picture while signed out. After that, every changed page was compared, by reading, with how it was before the revamp. Three things were wrong:

- **The round picture:** it always opens Settings again, signed in, signed out or with a session that ended.
- **Play in the queue's right-click menu:** it started the song anew, which throws the rest of the queue away. It now jumps to that song and keeps the queue.
- **Doubled lines in song menus:** Downloads offered "Remove download" twice, and song cards on some pages offered "Pin to speed dial" twice (that one was there before the revamp).

Each has a test. All Windows tests were run again after this (2,218 of the app, 149 of the library), and three failed. Two were about sound timing and passed four times out of four when repeated. The third, saving 400 synced records within 150 ms, kept failing at 163 to 421 ms while other programs used 67 to 83% of the processor. The code from before these repairs failed it in the same way (162 to 277 ms), so the repairs did not cause it. It should be run once more on a quiet laptop.

One change is on purpose and stays: a file opened with Ctrl+O now plays at once instead of joining the queue, as you chose for files and links.

### Telling people about a new version, 26 December

At your request, Riff for Windows now looks for new versions, from the next release on. It asks GitHub once a day and shows a pop-up on the page Riff opens on, or over Home, with Download, Later and Skip this version. Download opens the release page; the installer is run by hand. Settings, About has the switch and **Check now**. 0.50.1 and older cannot be told.

### Compared with 0.50.0 again, 27 December

You found songs from Speed dial opening as videos and suspected more had broken since 0.50.0. All changes to the app since then were gone through: playback, queue, radio, settings and saved data, every page and menu, and the 195 tests that were removed and 64 whose expectations changed.

- **Songs as videos:** YouTube lists many songs by their music video, and Riff opened the video for them. That rule was already in 0.50.0; 0.51.0 made it plain by filling Speed dial from the charts. Songs now play in the song player from Speed dial, Home, the charts, radio, artist pages, "See all" lists of songs, mood pages, playlists, Liked songs and downloads kept for a playlist. Lists of videos, a playlist named as videos, and search rows marked "Video" still open videos.
- **The video's sound (your next try, 27 December, 23:20):** the first fix opened the song player but still played the video's sound. YouTube's "Top 100" is a list of 100 music videos without a word on their songs, and plays kept in the history do not say they were videos. Riff now searches for the song by name, singer and, for titles in another script, length (`SongVersions.kt`). Of the first 40 videos of the real Global chart it found 37; the others are left out. The answers are kept in `song-versions.json`.
- **Still the video's sound on two tiles (your third try, 23:54):** your history showed "Dai Dai" and "Last Christmas" played as videos five times after their songs had been found at 23:48:19. A recent play keeps its place in Speed dial, and Riff held on to the old card with it, not just the place. Only the place is held now, and a played song waits until YouTube has said it is a song.
- **"Connect the source's Music account" for Hymn for the Weekend:** YouTube had ended the saved sign-in, which the other message said. Riff asks for a signed-in listener's songs with the account first, and gave up when there was none; songs the pointer had rested on were ready signed out and played. The same was true in 0.50.0. Songs now open signed out then, the queue stays, and a song that is playing goes on from the same place. Why YouTube ended the sign-in is not known; the sign-in code has not changed since 0.50.0.
- **Speed dial's pages:** when Speed dial was put back on 27 December it was filled for one page only, and showed only your recent plays until the charts had come. It now fills all three pages, at once from the second start on.
- **Wi-Fi sync:** the full tests failed once, and the cause was a real fault, also in 0.50.0. A playlist made or removed on the PC while the phone's changes were being saved was not sent until something else changed. It has a test that failed before the fix.
- **Nothing else was found missing** that is not one of the decisions in section 8 or a removal in section 6. This was read and tested, not clicked through in the open app.

### What needs you

1. **Signed in:** telling YouTube what you play, full history, and moving songs, in one throwaway playlist only.
2. **By ear:** a long listen, DJ order, a world radio station, and skipping talk in a music video.
3. **In Windows:** the taskbar buttons, the jump list, starting with Windows, and the installer.
4. **Speed:** starting Riff, first visits to pages, and scrolling, in the open app.
5. **By eye:** album pages on a light cover, Home's shelf arrows, and "Your year in pictures" in Encore. It appears after 300 plays, 20 hours and 90 days of history.
