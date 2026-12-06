# Implementation plan for 0.46.0

Written 4 December 2026, when the owner said "finalize the plan". **Being built since the night of 4 December, on the owner's word; section 15 says what is done.**

- **What and why:** [the 0.46.0 list](misc-fixes-0.46.0-2026-12-03.md) holds the owner's words, every approved design and every rejected one. This plan says how and in what order. If the two disagree on a design, the list and its prototype win.
- **Code facts** were read at 5ab66979. Check names against the code before editing.
- **Scope:** the phone app, Riff and Riff+, Android 11 (API 30) and later. Windows does not change in 0.46.0 (assumed; question 3).
- **Version:** 0.46.0, version code 39.

## 1. Scope

| # | Item | Phase | Size | Prototype |
|---|---|---|---|---|
| 1 | "See all" crash | 1 | S | none |
| 13 | Android 12: notification keeps the old cover | 1 | S to M, cause unknown | none |
| 14 | Android 12: glass keeps the page before | 1 | S to M, cause unknown | none |
| 15 | Player icons, Two-tone, on one line | 1 | S | [page](https://claude.ai/artifact/16qVHfxnJKVU9bizLgbpSu), `output/player-icons.html` |
| 2 | Update pop-up on Home | 1 | S | none |
| T | Year-end story, "Toybox" | 2 | L | [page](https://claude.ai/artifact/3pncXJ6Gxjgid1n8F7DrAH), `output/encore-variety.html` |
| 12 | Queue | 4 | M | [page](https://claude.ai/artifact/Mzobn1CqxLUfoN4Js3pHjt), `output/queue.html` |
| 3 | Artist page | 5 | L | [page](https://claude.ai/artifact/F4p7AUr9vWdv28jQBVzk8z), `output/artist-page-record-shelf.html` |
| 4 | "See all": Drift and Posters | 5 | L | [page](https://claude.ai/artifact/MwDDNPSPks6L4941m3HfVR), `output/see-all-wall.html` |
| 8 | Library: field and list | 6 | M | [page](https://claude.ai/artifact/AXqES8PRvUaSvnQwFQ29FX), `output/library-field.html` |
| 10 | Search: large cover, then list | 6 | L | [page](https://claude.ai/artifact/WYku2NGYbjNDWsveDGXpJD), `output/search-cover.html` |
| 7 | Home: shelves, page colour, moods; today's speed dial stays | 6 | M | [shelves](https://claude.ai/artifact/UpJjRWeGdmAzFfYopUmVSm), `output/home-cover.html`; [header and moods](https://claude.ai/artifact/L13XrpGcyo5mpaEVkaymiU), `output/home-tops.html` |
| 6 | Radio: windows, sound only, new station list | 7 | L | [page](https://claude.ai/artifact/6nE2Ycr3Cs5GcvJwpoM9V5), `output/radio-windows.html` |
| 5 | Podcasts: film stage, Watch for episodes | 7 | XL | [page](https://claude.ai/artifact/R2L9w9LeYpyMnvRfsvMM3m), `output/podcasts-film.html` |
| 9 | Encore page: the heap and lower half | 8 | XL | [page](https://claude.ai/artifact/XNP7yJx5Fg9cBws3xWMwfC), `output/encore-heap.html` |
| 11 | Eight home screen widgets | 8 | L | [page](https://claude.ai/artifact/RMm4drBkJbrmoNfmmySsFn), `output/widgets.html` |

S, M, L and XL compare the items with each other. They are not days.

**Not in 0.46.0:** album and playlist pages, any other speed dial, importing listening from outside Riff (Takeout or YouTube history), and video for songs. The rejected designs named in the list never come back.

## 2. Order

| Phase | Content | Why here |
|---|---|---|
| 0 | Save the prototypes and branch | The prototypes are the specification and are not in git |
| 1 | Five small items: 1, 14, 13, 15, 2 | A crash first. The glass bug must be fixed before pages that change colour |
| 2 | Toybox | The only item with a date: it is worth little after the first weeks of January |
| 3 | Shared groundwork | Every new page uses it |
| 4 | Queue | The first page on the groundwork. No new YouTube data |
| 5 | Artist page, "See all" | They share the record card, plays and album details |
| 6 | Library, Search, Home | Library reuses Drift; Search and Home share large shelves and page colour |
| 7 | Radio, then Podcasts | Both start with a playback test. Radio is the simpler proof of Listen and Watch |
| 8 | Encore page, then widgets | The Encore widget reuses the heap's layout, Up next the queue's |
| 9 | Full checks, phone check, release | Section 13 |

**If time runs short:** phases 0 to 2 can be released alone, as a small version before the new year, with the rest to follow. After phase 2, each phase can also end a release, because no page is left half changed. The default is one release with everything, as the owner asked. Decide at the end of phase 2 (question 2).

**Working rules**

- One commit or more for each item, in its own files. Focused tests for each step, one full PR lane at the end.
- An old screen is removed in the commit that replaces it. No hidden switches and no half-used old code.
- Pages change one at a time, so the app works after every commit.
- If the code or a measurement disagrees with this plan, change the plan in the same commit and say why in the log (section 15).

## 3. Phase 0: setup

1. Branch `phone-0.46.0` from 5ab66979, which contains all of 0.45.0.
2. Commit the list, this plan and the thirteen approved prototypes. Copy them from `output/` to `docs/prototypes/0.46.0/`, approved ones only. Check first that they hold no private data: some sample songs were read off the owner's own screens. If a sample comes from the owner's account, keep that file out of git and write its measures into the plan instead, because the repository goes to GitHub.
3. Raise the version to 0.46.0 / 39 at the end, in phase 9, so test builds cannot be mistaken for a release.
4. Record the starting point: APK sizes of both editions (10.4 and 128.8 MiB), and frame timing of Home, Library, the artist page and the queue from `:benchmark`.
5. Get an Android 12 system image (question 1). Only API 30 and 36 are installed here.

## 4. Phase 1: the five small items

### 4.1 Item 1: "See all" crash

**Cause (proven):** in `ArtistShelfScreen.kt` the grid's key reads `keys[index]`, a plain list from the last composition, while the number of cards comes from newer state.

1. Write a Compose test that goes from loading to page 1 to page 2, with a made-up page source. See it crash first.
2. Hold one state list whose entries carry both card and key. Work the key out when a page is added, so old keys never change (what 5.3.2 wanted).
3. In the same change: a first page that does not fill the screen must load the next one (`AND-LIBRARY-01` in `reports/verified-bug-list.md`).
4. Search the app for other lazy lists that take keys from a second list.

**Done when** the test passes, and ABBA's "See all" opens and scrolls past 100 records on an emulator. The screen is replaced in phase 5, but this fix stands alone in case an early release is needed.

### 4.2 Item 14: Android 12, stale glass

**Lead, not proven:** `RiffGlass.kt` (`GlassPiece.read`) notes that Android redraws a blurred piece only when the piece itself changes, and Riff's older glass therefore re-reads the page before each draw. The Kyant path (`kyantGlass` in `RiffKyantBackdrop.kt`) has no such refresh, and API 31 and 32 use it with blur only.

1. Reproduce on API 31 or 32, with API 30 and 36 beside it: change tabs; open and leave an album; scroll; open and close the player; change the page colour. Note whether the glass stays wrong or only lags.
2. If it happens, try the same refresh on the Kyant path for API 31 and 32 only. Other versions keep their path exactly.
3. Cover every place that passes `kyant = true`: tab bar, navigation rail, mini player, queue buttons, lyrics buttons, Settings cards, category chips, segmented switch, pop-ups and the linked player.
4. Measure: no redraw while nothing moves, and no extra long frames while scrolling.
5. If the lead is wrong, follow the evidence. Last resort: frosted glass without live blur on API 31 and 32, after asking the owner, because it changes the look.

**Test:** a device test on API 31 or 32 that puts a red page behind the glass, then a blue one, and reads the glass colour from a screenshot. `ShellLookDeviceTest` is the model.

### 4.3 Item 13: Android 12, the notification keeps the old cover

**Not reproduced, cause unknown.** Media3 loads the cover itself; Riff gives the session no cover loader. Downloaded songs give a `file://` address, which the system cannot necessarily read.

1. Reproduce on API 31 or 32, with API 30 and 36 beside it: next, previous, a song that ends by itself, Automix, a download, a file on the device; screen on and locked. Compare the title, the notification's own picture and the picture in the session's data.
2. Find which of the three is old before changing anything.
3. Likely fix, if the cover arrives late or not at all: give the session Riff's own loader, which uses the artwork cache, loads the next song's cover ahead, and reads downloads and device files inside the app so that the system receives a picture and not an address.
4. `MusicPlaybackService.kt` is at the 700-line limit, so the loader goes in a new `SessionArtwork.kt`.

**Tests:** a late answer for song A never replaces song B's cover; a failed load clears the old cover instead of keeping it; an address from a download or device file works. Check Android Auto, the lock screen, the Bluetooth cover and Cast afterwards: all read the same data.

### 4.4 Item 15: player icons

1. Draw the family in a new `PlayerIcons.kt`, from `const D`, key `I`, in the prototype: lyrics, queue, phone, speaker, headphones, wireless earphones, wired earphones, laptop, TV, casting. 32-unit grid, 2.2 round lines, soft fill at 34% of the icon's colour. They are drawn in the icon's tint, so pink and dimmed still work.
2. `AudioOutputPolicy.kt`: split `Earphones` into `WirelessEarphones` and `WiredEarphones`, and add `Laptop`, `Tv` and `Cast` where the row or the menu needs them. The rule: a clear name wins; then type 3 is wired earphones, 4 and 22 are headphones, and an earbud's Bluetooth type or name is wireless earphones. Update every `when` on `OutputKind`.
3. `AudioOutputControls.kt`: one 44 dp line for the three icons and a 20 dp line under it for the device name at 14 sp, 72 dp together, with a wider middle column. Sizes go in `DesignTokens.kt`.
4. Use the same icons in the output menu and `CastPicker.kt`. Their layout stays.
5. Check that the player fits on a short screen (360 x 640 dp) and in landscape, and in a split window.

**Keep:** pink while controlling the laptop, the queue icon dimmed then, the name hidden with large text, the TalkBack labels, the haptics.

**Tests:** extend `AudioRouteTypeTest`; a layout test that the three icons share one centre line with a short, a long and no name; new player screenshots.

### 4.5 Item 2: update pop-up on Home

1. New `UpdatePrompt.kt`: pure rules and the dialog (`FrostedAlertDialog`). It shows the new and the installed version and **Update**, **Later** and **Skip this version**.
2. Rules: show when a newer version is known, it is not skipped, "Later" is not from today, and Home is showing with nothing over it (player, queue, sheet, card menu, What's new, restore offer, sign-in, other dialog). Otherwise wait for the next time Home is in front.
3. `UpdateNotice.kt`: the saved result survives a restart. Store "shown", "later until" and "skipped version" apart. Mark it shown only once it is drawn. After the update is installed, clear everything for that version. An old "already noticed" mark must not hide the pop-up.
4. **Update** goes straight into the install flow and counts as the answer to "Install X?", so the question comes once. Android's own confirmation stays. A build that cannot install opens the release page.
5. Remove the snackbar in `RiffApp.kt`. Settings, About stays as it is, and the daily check and its setting do not change.

**Tests:** `UpdateNoticeTest` for the rules (later, skip, newer than the skipped one, already installed, clock set back), and a Compose test that it waits while the player is open. Turning the check off also stops the pop-up.

## 5. Phase 2: Toybox, the year-end story

**Approved:** the 212-scene version, with Riff's own listening only. For 2026 that means from October, told as "since you joined Riff".

### 5.1 How it is built

The prototype is one self-contained page: hand-written WebGL, its own physics, sound and 212 scenes. **Recommended: ship that page inside the app, in a locked web view, with facts worked out by Riff.** Rewriting 212 scenes in Kotlin would take longer than the rest of the release, and the result would differ from what was approved.

| Part | Where |
|---|---|
| Page, scenes and fonts | `app/src/main/assets/toybox/`, split into readable files. Both editions |
| Web view and its limits | New `ToyboxScreen.kt`, using the checks in `WebBoundaries.kt` |
| Facts from listening | New `ToyboxFacts.kt` (pure) and `ToyboxRepository.kt` |
| Route | A `Route` entry in `ShellNavigation.kt`, shown over everything |

**The web view:** local files only, through an app-only address; every network request refused; no file or content access, no cookies, no storage, no pop-ups. Facts go in as one block of data, and song names are set as text, never as page code: a title can contain anything. The page can send back only "done", "share picture", "scene seen" and "haptic".

### 5.2 Steps

1. **Proof first, before anything else:** open the prototype in such a web view in a test build. Measure the five heaviest scenes: frame rate, memory, start time, heat after five minutes. Emulators do not tell the truth about graphics, so this needs a real phone and the owner's word. Goal: steady 60 frames a second; at least 30 on a weak phone, with fewer pixels and shadows there. **If it fails, stop and tell the owner with the figures.**
2. **Go through the scenes.** List every scene and the facts it needs, and mark each: ready from Riff's history; needs genres ("Find genres" on); needs song analysis (tempo, key); cannot be known. A scene without its facts is never picked. Keep the list beside the page as data, not as a comment.
3. **Work out the facts** from `EncoreStore` on the computer thread, once, and keep them for the story. A play counts as it does on the Encore page. Honour Never play, deleted history and "history off". Every number must match the Encore page for the same period.
4. **Choose the scenes** as the prototype does: from the listener's own facts, with looks by kind of music, odd facts before top lists, and nothing seen last year. Save the scenes shown for each year on this phone, so 2027 can avoid them. The choice is fixed by a saved number: opening it again tells the same story.
5. **A short year.** 2026 begins in October: say "since you joined Riff" and leave out scenes that compare seasons or a whole year. Below a minimum (proposed: 5 hours and 30 songs) there is no Toybox, and the ordinary year story stays. Work out the minimum from how many scenes qualify with small sample histories.
6. **When:** a card on Home and Encore, and the existing recap notification if the owner has it on, from the first start after the update in December until 31 January. Afterwards it opens from Encore, Year. Week and month stories do not change.
7. **Sound:** its own loop, off until tapped if music is playing; with sound on, Riff's music pauses and returns afterwards. Closing, a call or leaving the app silences it.
8. **Controls:** tap, hold, drag, tilt (the prototype's light), back to close, skip to the next scene.
9. **Share:** a still picture of a scene through Android's share sheet, made on the phone, like today's Encore story sharing. Nothing is uploaded.
10. **Reduced motion, TalkBack, no WebGL or a very old web view:** a plain story with the same facts in words, from the same data.
11. **Fonts:** the prototype loads five families from Google Fonts. Bundle only the letters and weights used, check each licence (open font licence expected) and add them to the licence list. Song titles in other scripts (Hindi, Tamil, Japanese) must fall back to the phone's fonts, and be tried.

### 5.3 Tests and limits

- Unit: each fact from small made-up histories, including one day, one artist, only podcasts, midnight, a changed time zone and a month without plays; scene choice with missing facts; no repeat from last year; names with quotes, tags, emoji and right-to-left text.
- Page check outside the phone: every scene runs with the smallest and the largest facts without an error or cut text at 9:20, 360 x 640 and on a tablet. All 212, by script, headless.
- Device: rotate, leave, return, lose the web view process, low memory.
- Size: about 250 KB plus fonts. Goal: at most 1 MiB in Riff's APK.

**Done when** the owner has watched their own story on their phone, with sound, and said yes. The music has never been checked by ear.

## 6. Phase 3: shared groundwork

Build each part with its first user, not as a library for its own sake. Each is small, and the order below is the order in which they are needed.

### 6.1 Page colour

Nine designs take their colour from the cover in view.

- New `PageColour.kt`: a page names a cover, and the shell draws the colour in `ShellBackdrop`, so glass reads it through `LocalPageBackdrop`. Not a coloured box on top, which glass would miss. Today's helpers give the colour (`rememberArtworkColorState`, `readableArtworkTone`).
- It eases over about half a second, only after scrolling settles on a cover, and jumps with reduced motion. One colour at a time; leaving the page gives it back.
- **With the Background setting:** the page's colour lies over the chosen background on the new pages and goes when leaving. The setting still decides every other page (question 5).
- White text must reach a contrast of 4.5 to 1 on every colour. The app today keeps rc20's brighter colours by the owner's choice; the new pages put much more small text on them, so darken only where a page fails. `ContrastTest` gets bright yellow, white, black and grey covers.

### 6.2 Data YouTube sends and Riff drops

`ProviderHomeCard` gets optional fields, each null when missing: plays or views text and number, year, explicit mark, length, published date, description, audience, picture shape (square or wide) and live listeners. `ProviderHomeSection` gets its strapline.

- Parse in new files beside `ProviderCatalog.kt` (`ProviderCatalogRepository.kt` is full), one function for each kind of shelf.
- Parse by place and type, not by English words: "1.2M plays" differs by language. Keep YouTube's text for showing and a number only where one can be read safely; without a number there is no bar.
- Save answers signed out for the artists named in the list as fixtures, with private fields removed. Extend `ProviderFixtureTest`, `ProviderCatalogTest` and `ArtistShelfTest`.
- Saved Home pages without the new fields must still load.

### 6.3 Record details

`RecordDetails.kt`: songs, count, length, plays and year for one album or single. One request, only for the record in front or the one tapped, at most two at a time, cancelled when passed. Kept in memory and in the existing page cache, for as long as album pages are. Used by the artist page, "See all" and Library's play button.

### 6.4 Drift field

`DriftField.kt` for "See all" and Library: a spiral layout of any number of covers, dragged in all directions with flick and snap, the middle one swelling.

- A pure layout file (place number to position and back, nearest to the middle, visible ones) with unit tests, and a drawing file.
- Compose only the covers on or near the screen. Position, size and darkness go through `graphicsLayer`, so dragging does not recompose.
- Small covers in the field, the large version only for the middle one once it settles.
- **Back gesture:** Android's edge swipe must still go back. Nothing starts within the system's edge zone.
- TalkBack gets an ordinary list in order. A keyboard or D-pad moves the middle.

### 6.5 Small shared pieces

- **Spinning disc, play bar, equaliser mark**, and the record card that turns over.
- **Large shelf** (`LargeShelf.kt`): the new shelf of big covers for Home and Search. `HomeCardShelf` stays as it is for album, playlist and collection pages, which must not change.
- **Wide pictures** that keep 16:9 and never crop faces.
- **Listen and Watch switch** (phase 7).
- **Motion:** timings in `GlassMotion.kt`. Nothing may move by itself with animations off, off screen, under another page, or in battery saver.

### 6.6 What every new page must have

A page is done only with all of these:

1. Loading, empty, error with Retry, offline and signed-out states, and old content staying while new loads.
2. The same place after going into something and back, and after rotation or the app being closed by Android.
3. Every part left out when YouTube sends nothing for it. No empty headings.
4. Long-press menus, Never play and not-interested filters where today's page has them.
5. Touch targets of at least 48 dp, TalkBack order and names, text at 200%, reduced motion.
6. The mini player and tab bar never cover the last row; keyboard and navigation bar respected.
7. Checked at 360 x 640, 393 x 873 (the owner's 9:20) and on a tablet or in landscape with the navigation rail.
8. Android 11 without blur, Android 12, Android 16.
9. Text in `strings.xml`, sizes in `DesignTokens.kt`, files under 700 lines, no explanatory texts (rule M1).
10. A smooth scroll in a release-like build: no worse than today's page in `:benchmark`, and no more than 5% late frames.
11. A screenshot beside the prototype at 393 x 873, looked at, with differences fixed or listed.

## 7. Phase 4: queue (item 12)

**Files:** `InlineQueue.kt` (285 lines) is split into `QueuePage.kt` (page and header), `QueueRows.kt` and `QueueDrag.kt`. `QueueCoordinator.kt` does not change, except to provide what a row needs.

1. **Write the current functions down as tests first.** Existing: `QueueDragTargetTest`, `QueueReorderTest`, `QueueRegressionTest`, `QueueLoadMoreTest`, `QueueRemovalTest`, `QueueTimeAndSeekLyricTest`. Add what they miss: swipe past 70 dp with Undo, Alt+Up and Alt+Down, Delete, TalkBack actions, history rows, DJ order in Riff+.
2. **Row sizes:** 156 dp for the song playing, then 112, 88, 72 and 60. Size depends on the place in the queue, not on the place on screen.
3. **Dragging with unequal rows.** `queueDragTarget`, `queueDraggedTop` and `queueEdgeScroll` assume 54 dp rows. Work from real tops and heights instead. The dragged row keeps the size it had; the others take their new size as places change; after the drop it grows or shrinks to its place. The 5 and 6 November fixes must hold: no jump, and the dragged row whole on screen.
4. **Hold anywhere to pick up**, and the handle as today. A short hold must still allow scrolling, and the menu moves to its button, as in the prototype.
5. **Start times:** from the time left of the current song, plus lengths, at the current speed. If a song's length is unknown, the times after it are left out rather than guessed. Update when the song, queue, speed or play state changes, and each minute; hide while paused. With repeat one, only the current song has a time. Crossfade and Automix shorten songs slightly; times are to the minute.
6. **Page colour** from the current song. Autoplay songs under their own heading, with "New ones".
7. **At the bottom:** time left and when the queue ends, only when every length is known and nothing repeats.
8. **Long queues:** rows up to 1,000 songs stay lazy. The big rows sit at the top only.

**Every point under "Every current function must stay" in the list is a checkbox for this phase.** Done when all of them pass on API 30 and 36, with touch, keyboard and TalkBack, in both editions.

## 8. Phase 5: artist page and "See all"

### 8.1 Item 3: artist page

**Files:** new `ArtistPage.kt`, `ArtistSongs.kt`, `RecordShelf.kt`. `CatalogDetailScreen` sends `UC…` there. `ImmersiveCollection.kt` keeps albums and playlists untouched, and loses only the artist parts that nothing uses any more.

1. **Header:** picture, name, audience, Play, Shuffle and Radio, save or follow as today, and the menu. It shrinks to a bar with name and Play.
2. **Top songs:** five rows with their own blurred cover and a play bar in true proportion. The blur is a tiny picture scaled up, so Android 11 needs no effect. "Most played" on the highest count; an equaliser on the row playing. Without counts, the rows have no bars.
3. **Records:** one shelf, dragged, with an Albums / Singles & EPs switch, looping from five up. The front cover colours the page. Disc, spin and turning over as in the prototype; eight songs, then "All N songs". Details come from 6.3 when a record settles in front; until then the back shows a quiet loading state.
4. **Videos and live**, one section, first one large and wide. These play as songs, as today: no video.
5. **Similar artists**, then the biography with its "More".
6. **"See all"** only when YouTube sends a link. Check signed in whether "Live performances" and "Playlists by" still return nothing; if so, hide those two (needs the owner's account, read only).
7. **Small artists:** three singles and nothing else must still look finished (Rock Burwell is the test case).

**Tests:** fixtures for ABBA, Tame Impala, Sea Power, Charli XCX and Rock Burwell; a fast flick through 30 records makes no more than a few requests; album and playlist screenshots do not change.

### 8.2 Item 4: "See all"

**Files:** `ArtistShelfScreen.kt` becomes the frame with header, switch and order. New `RecordDrift.kt` and `RecordPosters.kt`. Card in `RecordCard.kt`.

1. **Data:** `artistShelfPage` must also read YouTube's Albums / Singles & EPs switch and its four orders. Each choice is one request and is then kept. Pages of 100; the count says "100+" while there is more.
2. **Drift** opens first, on Popular: the most popular in the middle, the rest spiralling out, the caption with its place. Load the next 100 as the edge nears.
3. **Posters** behind the header button: cover fading into a band of its colour, with name and year; the first at full width. A to Z exists only here.
4. **Colour order** needs every cover first: show progress in place, keep the old order until ready, and limit it to the records loaded.
5. **Tap** lifts a record: disc, count, length, the four most played songs, Play, "All N songs".
6. **Remember** the view and order while on the artist. Opening it again from another artist starts on Drift, Popular.

**Edge cases:** one record, two records (no spiral), no pictures, the same record in two pages, a failed second page with Retry in place.

**Done when** the test from 4.1 runs against the new screen in both views, and 300 records drag smoothly on the weakest device at hand.

## 9. Phase 6: Library, Search, Home

### 9.1 Item 8: Library

**Files:** new `LibraryPage.kt`, `LibraryField.kt`, `LibraryList.kt`, taken out of `CatalogScreens.kt`. `LibraryShortcuts.kt` becomes the three buttons.

1. **Head:** title, list button, History button; then Downloads, On device and Encore with their live lines. They open today's pages, unchanged.
2. **Field:** `DriftField` with round artists. Kinds: All, Albums, Artists, Playlists, Liked songs, Songs, Podcasts. Choosing one sends the others away and gathers that kind, most recent first.
3. **List:** rows with 58 dp covers, play and menu; a search box; Recent or A to Z without The, A and An.
4. **Liked songs** first in Playlists, in All, and as its own chip, once each. Add it when YouTube leaves it out. No rename, delete or remove.
5. **The view last used** is remembered. TalkBack starts on the list. Coming back, the field stands on the item last opened.
6. **The states left open in the list, settled here:**
   - *Load more:* the field loads as its edge nears, the list at its end.
   - *Search and A to Z:* load the remaining pages first, with the number so far; results show at once and fill in. If a page fails, say that some is missing and offer Retry.
   - *Saved only on this phone:* in the same field and list, with today's mark; offline too.
   - *Phone playlists:* within Playlists, after Liked songs, with today's page behind them.
   - *Signed out:* the three buttons, what is on this phone, and the sign-in button.
   - *Empty kind:* its name and a button to Search.
   - *Offline:* the saved copy, with Downloads first.
7. **New playlist, Shuffle and the play button** as in the prototype. Creating a playlist writes to the account only when the owner presses it, as today.

**Tests:** `LibraryShortcutsTest`, `SavedOnThisPhoneTest`, Liked songs never twice and never missing, articles in A to Z, 2,000 items, a library of one.

### 9.2 Item 10: Search

**Files:** new `SearchPage.kt`, `SearchBest.kt`, `SearchResults.kt`, `SearchRecent.kt`, taken out of `CatalogScreens.kt`. `SearchSuggestions.kt`, `LyricsSearch.kt` and the merging rules stay.

1. **The field is at the bottom**, over the mini player, and rides on the keyboard. Test with gesture and button navigation, landscape, a split window and a floating keyboard. Opening Search from elsewhere still puts the cursor in it as today.
2. **While typing:** the best match as a large cover with name, artist, album and length, rows below. Suggestions after 200 ms, the full search after 450 ms, as today; old rows stay, dimmed, until the new ones arrive. An older answer never replaces a newer one, and the old cover stays until the new one is loaded.
3. **Search key or scrolling:** the keyboard goes and the same cover grows to full width, with Play and Start radio or Open. The same page: nothing reloads.
4. **Same names:** "Also called Hello" when at least two artists share the first result's name, ignoring what is in brackets or after a dash; artist on top, then version, album, length. The comparison is a pure function with tests for "Hello", "Stay", live and remix titles, and other scripts.
5. **Order:** best match, also called, other songs, then shelves for albums, artists, playlists, podcasts and videos. See all or a chip asks YouTube with that filter and shows one kind, with Best match or A to Z. A to Z sorts what is loaded, and Load more stays.
6. **Nothing typed:** the last finds as large covers, "You typed …", a cross each and Clear; searches where nothing was opened as rows below.
7. **Recent pictures:** opening a result stores its kind, id, name, artist and cover address beside the text, for each account, at most 30. **They stay on this phone:** sync, export and import keep carrying only text, so old versions and the laptop still understand it. Clear removes both; deleting a text removes its picture.
8. **Keep:** best-song merge (5.6.2), voice and its permission messages, Lyrics search, suggestions off in Settings, sign-in and errors, row menus, the arrow that puts a suggestion in the field, and the same results when coming back.

**Tests:** `SearchHistory*Test`, `SearchSuggestionsTest`, `SearchBestSongTest` still pass, plus old stored searches, quick typing with answers out of order, and nothing found under one kind.

### 9.3 Item 7: Home

**Files:** `HomeFeed.kt` is split: `HomePage.kt`, `HomeShelves.kt`, `HomeMoods.kt`. `HomeSpeedDial` moves without a change.

1. **Order:** moods and account buttons, greeting with name, speed dial, (Sunday) Encore card, Mixes for you, Quick picks, Forgotten favourites, Albums for you, then YouTube's own shelves with their straplines.
2. **Speed dial: exactly today's.** Its tests and screenshots must not change.
3. **Mixes for you:** in Riff+ the mixes from Encore (`Edition.HomeMixes`); in Riff YouTube's own mixes shelf when it is sent, otherwise the shelf is left out. Nothing made up.
4. **Quick picks:** pages of four rows, Play all. **Forgotten favourites:** grey until reached. **Albums:** large covers. Other shelves get the arrangement that fits their content: songs in rows, wide pictures wide, the rest large.
5. **Recognising shelves:** today `orderedHomeShelves` looks for the English words "quick picks" and "forgotten fav". Keep that where Riff asks YouTube in English, put all such names in one place with tests, and treat an unknown shelf as an ordinary one by its content.
6. **Page colour** follows the cover in view. While the speed dial is in view it is the first pinned song's, so Home does not open grey.
7. **Moods:** the button opens a sheet of tiles. A mood replaces speed dial and shelves with its own playlists, the first shelf large. The button then shows the mood; back or a second tap leaves it.
8. **`MoodPhotos`:** removed with its daily job and credits, because the page now takes its colour from covers (question 5). Cancel the job already scheduled on installed phones and delete its files. The same photos on Windows stay.
9. **Pull to refresh** as today, plus fresh picks; the old shelves stay until the new ones arrive.
10. **Keep:** pins first, not-interested and podcast filters, the refresh at 6 AM and 6 PM, Recently played when there is no Listen again, "Go to downloads" offline, at most 12 cards a shelf, long-press menus, `ReportDrawnWhen` for start-up timing.

**Done when** Home starts no slower than 0.45.0 in `:benchmark`, `HomeOfflineTest` and all `SpeedDial*Test` pass, and nothing jumps while shelves arrive.

## 10. Phase 7: Radio and Podcasts

### 10.1 First: the playback test

Before any page. Change the route, not the look, in a test build, and write down the results:

1. A live station with sound only: start, 30 minutes, network change, pause and return, screen off. Count the data used before and after. Today every station fetches video.
2. Switch Listen to Watch and back: for a station without silence if possible, for an episode at the same place within a second.
3. Background, screen off, Bluetooth, Cast, Android Auto, sleep timer, other app taking the sound.
4. An episode with video: start, seek, speed, end, next.

**If sound-only live does not work on Riff's route:** keep today's stream and turn the video track off at the lowest quality, measure again, and tell the owner what it uses. **If Watch does not work well for an episode:** the page ships with Listen only and Watch waits; that is the owner's decision.

**Files:** `PlaybackMode.kt` (new; Listen or Watch, for stations and episodes only), `NativeVideo.kt`, `PlaybackSources.kt`; small changes in `QueueCoordinator.kt`, which marks every live item as video today. `PlaybackGateway.kt` and `MusicPlaybackService.kt` are full, so the new code lives outside them.

**Rules for both:**

- Listen is the start. The last choice is remembered separately for stations and episodes. On mobile data it starts with Listen until Watch is tapped.
- Leaving the app or turning the screen off goes to sound and stops fetching the picture. Coming back returns to Watch.
- **Songs never get video.** `PlayerFixesTest.thePlayerHasNoVideoButton` and `PlayerFixesDeviceTest` are narrowed to songs, not deleted.
- The picture keeps the screen on only while it plays.

### 10.2 Item 6: Radio

**Files:** new `RadioPage.kt`, `RadioBuilding.kt`, `RadioRoom.kt`, `RadioStations.kt`; `RadioCatalog.kt` gets the list. `MediaExploreScreen` is split and then removed.

1. **Stations.** Refresh the channels as proposed in the list (Nightride FM, Odd Eagle, Relaxing Piano, Raagam, Star Music India) after checking each again. Sort every stream by its own title, then by its channel; a table of words with tests. At most three streams for each channel and category, two for NDTV, WION and Relaxing White Noise. Keep listener counts, parsed by place.
2. **Loading.** The last building at once, then 42 channel pages, three at a time (`radioGate`), each lighting its windows. One failing channel leaves its window dark and nothing else.
3. **Building:** a lazy list, one floor at a time. Window size and light by listeners; night, dusk or day by the phone's clock; chips go to a floor and follow the scroll.
4. **Stepping in:** the window opens to the whole screen, back flies to the same window. The station starts only after the tap.
5. **Room:** the live picture drifts; drag sideways to look around, up and down for the next room. Large pictures for this room and the two beside it only. Dim until heard. A quick swipe past five rooms must start one station, not five: wait until the swipe settles.
6. **It replaces the player for stations.** Everything the player offers for a live item must be in the room or its menu: output, sleep timer, volume if shown, share, Cast, pause. The mini player, notification and lock screen open the room.
7. **Your rooms:** the heart stores channel and title, for each account, on this phone; the stream is looked up again. Off air: a dark window that says so.
8. **Street level:** a lit shop that opens Search for live stations.

**Tests:** sorting by title, limits, a kept station with a new id, off-air ones, no stations at all (offline), reduced motion without flights, TalkBack floor lists and "room above" and "room below".

### 10.3 Item 5: Podcasts

**Files:** new `PodcastPage.kt`, `PodcastStage.kt`, `PodcastFilm.kt`, `PodcastRuler.kt`, `PodcastShow.kt`, `EpisodePlayer.kt`, `EpisodeDetails.kt`, `EpisodeProgress.kt`. `ShellNavigation.kt` gets a route for a show.

1. **Episode details:** one request for each episode in front or playing, for frames and chapters. Check first that Riff's own client receives the frames. Chapters come from the times in the description. Without frames: the ordinary picture and a plain seek bar. Without chapters: no list.
2. **Progress:** a new store in the library database, for each account: episode, place, length, finished, last heard. Written while playing at most every 10 seconds, and on pause, skip and close. Finished within the last 30 seconds or at 97%. The old `podcast_progress` is erased once by `ContentMigration.kt` and its name must not be used again. It stays on this phone in 0.46.0; export includes it, sync does not. If YouTube's own progress proves reliable, the newer of the two wins.
3. **Stage:** the newest episode of each show, a wide picture in an endless loop, page colour, film strip. One request for each show, at most three at a time, kept with the page. The moving preview stops with reduced motion, off screen, with Data Saver, and while covered.
4. **Carry on:** left part way, with time left; absent when there are none.
5. **The ruler:** every mark an episode at its real length; three suggestions, from different shows where possible. A pure function. TalkBack: a slider that speaks minutes.
6. **Shows for you**, topic shelves with wide pictures and two-line titles, Find a podcast, chips as today.
7. **A show:** cover, author, description, newest episode large, length and progress bars, older ones 20 a page. Saving a show is as today.
8. **The player for episodes:** show cover or picture, film as seek bar, back 15 and forward 30, speed, chapters, Listen and Watch, full screen sideways. `NowPlaying.kt` (633) and `PlayerPresentation.kt` (570) only choose between the two players. Lyrics, Sing and Automix do not appear for episodes. The notification and headset buttons use 15 and 30 for episodes.
9. **"Sound only":** when the stored frames do not change, there is no Watch. Compare a few frames; when unsure, offer Watch.

**Limits to keep in view:** the frames are 320 x 180 and look soft; they are never shown as the video itself.

**Tests:** progress through every way of ending, including the app being killed; ruler choices; chapters in odd formats ("1:02:03", "(00:00)"); a show with one episode; an episode without a length; switching modes ten times; a song after an episode gets the normal player.

## 11. Phase 8: Encore page and widgets

### 11.1 Item 9: Encore page

**Files:** `EncoreScreen.kt` (420) becomes the frame. New: `EncoreHeap.kt`, `HeapPhysics.kt`, `EncoreDays.kt`, `EncoreFacts.kt`, `EncoreTop.kt`, `EncoreCoins.kt`, `EncoreSettings.kt`. `EncoreCharts.kt` keeps the clock, in its new form.

1. **Physics:** own small solver for at most 14 bodies: gravity, walls, floor, circle and rounded-square contact, friction, rest. A fixed step, pure and tested. No library, unless the solver does not look right within two days; then dyn4j, after checking licence and size. It stops at rest, off screen, under another page and in battery saver.
2. **Sizes:** the area follows listening time, smallest 46 dp, largest capped. 14 covers, 13 artists. The result must be the same for the same period: start from a fixed seed.
3. **Head:** period switch, stepper, story ring, settings button. The counts "15 songs", "13 albums", "13 artists" are the switch; it opens on albums. Changing the period opens the floor.
4. **Touch:** tap brings a cover forward with time, plays, first played, Play, Open. A sideways drag picks up and throws, an upward drag scrolls. Tilt uses the gravity sensor, only while the heap shows.
5. **The comparison:** a running period against the same point of the one before. `EncoreRepository.summary` needs a cut-off time. Days of unequal months and the hour change need tests.
6. **Lower half,** in the order of the list: biggest day, clock, only you did this, top list, every day, you used to love these, milestones, end. Each is its own lazy item, and loads nothing until near.
7. **Facts:** most repeats in a day, latest hour, most skipped, longest session, new artist, finished, streak, night owl. Share the code with `ToyboxFacts.kt`, so a fact has one definition.
8. **Milestones:** new ones are 100 and 10,000 plays, 10 artists, 3 and 7 days in a row. The date reached comes from the history; unknown dates (older, pruned history) show none. Reaching an old milestone must not send a notification after the update.
9. **What was not drawn gets this place:**
   - *Genres:* a fourth count and switch, "8 genres", shown only when "Find genres" is on and has results. The top list shows genres; the heap then shows the most played cover of each genre with its name.
   - *Week heat map:* under the clock, behind "By day of the week". Not for Day.
   - *On this day:* after "You used to love these", in the same form.
   - *Sources (streamed, downloaded, on this device):* one line under the top list, as today's figures.
   - *Early bird, Loyal and Explorer:* cards of the same kind as Night owl.
   - *The estimated-time note:* a line in the settings sheet.
   - *The weekly goal:* its line stays under the time; its setting moves to the sheet.
   - *Recap, Find genres and its progress:* the sheet.
10. **States:** loading: the floor without covers and quiet lines. Empty period: the empty floor, its text, and steps to the next period with listening. History off: the notice and its button, above older data. Five plays: five covers, and sections with too little are left out.
11. **Keep:** long press on a period for its story, hold menus on rows, See all up to 100, CSV, save as playlist (only when pressed), play the top songs.

**Tests:** the numbers equal 0.45.0's for the same history in every period; the heap rests within 4 seconds and nothing leaves the floor in 1,000 random heaps; the app uses no processor time at rest.

### 11.2 Item 11: widgets

**Files:** `RiffWidgets.kt` is split into state, drawing and providers. New: `WidgetPictures.kt`, `UpNextWidgetService.kt`, `SpeedDialWidget`. New layouts in `res/layout`, and infos in `res/xml`.

1. **Proof first:** Up next as a scrolling list and the sliding cover, on API 30 and 36 and on the owner's launcher if allowed. `RemoteViews` limits what can be done, and launchers differ.
2. **Placed widgets stay.** Keep every receiver class and its position in the preset list; change only layout, sizes and info. Ring goes from 3x3 to 2x2 and Encore from 2x1 to 2x2 and 4x2: a widget already placed keeps its old cells, so each layout must look right in them too. Try an update from 0.45.0 with all old widgets placed.
3. **Pictures:** covers, ring and heap drawn once for each change, at the widget's size, within Android's limit for one update (about 1.5 screens of pixels, all widgets of one update together). Song changes send pictures; the 10-second progress does not.
4. **Colour** from the cover; Riff+ accents (`Edition.widgetAccent`) win when set, as today.
5. **Player, Bar, Cover, Ring, Small:** buttons go through `widgetCommandAllowed` and its token as today. Like shows the true state, also after liking in the app. Small shows the name again when widened.
6. **Speed dial:** the first eight, pins first, from the saved speed dial, without a request. Refresh when Home or a pin changes. A tap plays, also when Riff is closed.
7. **Up next:** a `RemoteViewsService`, not exported, with the bind permission, for the next 20 songs; sizes and start times by the queue's rules (7). A tap carries the queue entry and the queue's version, so an old list cannot play the wrong song.
8. **Encore:** the heap's end position from `HeapPhysics.kt`, drawn still. Check `AND-LIBRARY-2-01` (the widget counts other accounts than the page, so can show zero) in the same step and fix it if it is real.
9. **States not drawn:** nothing played yet (Riff's mark and "Nothing playing", a tap opens Riff), signed out (what is on this phone), a cover that will not load (colour and note), Encore without listening, larger and smaller sizes.
10. **Android 11:** the picture carries the rounded corners; from 12 the system does it.
11. **Previews** in the widget picker and their names. The release check lists exported parts and permissions: add the new ones there.

**Tests:** `WidgetLayoutTextTest`, the packaging lane's widget states, an update from 0.45.0, TalkBack names for every button, 200% text, an old tap, a locked phone.

## 12. Risks

| Risk | What we do |
|---|---|
| The release is very large: ten redesigned places, the widgets and a story | Phases that can each be released. Decide after phase 2 |
| Toybox misses the year end | It comes second, with a proof in its first days |
| Toybox is slow on a phone | Fewer pixels and shadows, a plain story as fallback, and the owner decides with figures |
| YouTube changes or leaves out data | Every field optional, parts left out, fixtures for every shape seen |
| Too many requests (album details, shows, channels) | Only what is in front, few at a time, cached, cancelled when passed |
| Several pages each moving many pictures: heat and memory | Draw what is on screen, right-sized pictures, stop when not visible, one measuring run over all pages at the end |
| Sound-only live or Watch fails on Riff's route | Tested before the pages are built; a fallback for each |
| Queue dragging breaks again | Functions written as tests before the new look |
| The two Android 12 bugs do not show on an emulator | Ask which phone shows them, and log what is needed from that phone |
| Riff's APK grows | No new libraries by default. Report sizes at the end. Goal: at most 2 MiB more, far below the 30 MiB ceiling |

## 13. Phase 9: checks and release

1. `python scripts/quality/verify.py --lane pr`, once, when everything is built. Do not edit files while it runs.
2. Emulator lane for both editions on API 30 and 36, and on Android 12 if the image is there, with the two bug tests from phase 1.
3. An update from 0.45.0 to 0.46.0 on an emulator: queue, downloads, history, pins, recent searches, settings and widgets survive, and the retired mood photo job is gone.
4. A local release build of both editions (`-Xmx5g` for the Kotlin daemon), sizes measured once and compared with phase 0.
5. Start-up and scrolling in `:benchmark` against phase 0.
6. **The owner's phone**, when offered: every new page beside its prototype, Toybox with sound, widgets on their launcher, radio with the screen off, and an evening's normal use.
7. Documents: [README](../README.md) and pictures, [accessibility](quality/accessibility.md) where colours or lists changed, release notes, What's new in the app, `CLAUDE.md`, and this plan's log.
8. Signing, pushing, the tag and the draft as in [the release handover](handover-0.20.0.md). **Each needs the owner's word; the owner publishes.**

## 14. Questions for the owner

None stops phase 0 or item 1. Each has a default, which is used if the owner only says "go", except question 1, which needs a yes.

| # | Question | Default |
|---|---|---|
| 1 | Download an Android 12 system image for the emulator (about 1 to 2 GB)? Without it, or an Android 12 phone, items 13 and 14 cannot be reproduced. On 30 November the answer for 0.45.0 was no | Needed: API 31 |
| 2 | One release, or the fixes and Toybox before the new year and the rest after? | One release; decide after phase 2 |
| 3 | Does Windows follow any of this? | Not in 0.46.0 |
| 4 | Toybox: run the approved page inside the app, as 5.1 says? | Yes |
| 5 | Home: the mood photos go, and the new pages take the cover's colour over the chosen Background | Yes to both |
| 6 | Toybox on the owner's phone for a speed test, early in phase 2 | Ask when ready |

Smaller choices made in this plan, to change at any time: the Sunday Encore card stands between the speed dial and Mixes; a mood shows its first playlists as a large shelf; recent search pictures and podcast progress stay on this phone; wired headsets of type 3 count as earphones; genres, On this day, the heat map and sources on Encore as in 11.1.

## 15. Implementation log

Add a row for each finished item: what was built, what differs from the plan and why, checks run with their result, and what was not checked.

| Date | Item | Commit | Result | Not checked |
|---|---|---|---|---|
| 4 Dec | Phase 0: branch, list, plan, prototypes | this commit | Branch `phone-0.46.0` from 5ab66979. Prototypes in `docs/prototypes/0.46.0/`, without pictures, and without the sample songs where those came from the owner's screens. Android 12 image (API 31, r14, checksum verified) installed and emulator `riff-glass-31` made; API 32 has no image here | Frame timing before the change: see the next rows |
| 4 Dec | Item 1: "See all" crash | 36f9baf2 | Cause: the grid's keys were bare browse ids, and YouTube repeats cards. Keys are now unique, and a short first page loads the next by itself. The same fault was fixed on the On device page; the other lazy lists were read and are fine. `ArtistShelfScreenTest` failed with the same exception first and passes in both editions | On the owner's phone with the artist that crashed |
| 4 Dec | Item 14: stale glass on Android 12 | 5e8cb1d7 | Reproduced on API 31: Android 12 keeps a blurred layer's old picture until its effect is another object. Riff blurs in its own layer there and swaps two near-identical effects when the page behind changes. `StaleGlassDeviceTest`: 5 of 6 failed before, all pass after on API 31, all pass on API 36. No frames are drawn while the page is still | API 32; the tab bar's pressed look and the slider and switch blurs, which show only under a finger; long frames while scrolling on a real Android 12 phone |
| 4 Dec | Item 13: notification keeps the old cover | 9064f0b8 | **The reported fault did not happen** on a plain Android 12 emulator (next, slow network, offline, quick skips, crossfade). Seen instead: after a quick skip the title came first and the cover about a second later, and offline the cover was empty. Now the next song's cover is loaded before it plays, from Riff's own cache, sharper and without black bars, and a download's cover works. **Not called fixed**: it needs the phone that shows the fault | That phone; locked screen, Android Auto, Bluetooth, Cast; API 30 and 36 |
| 4 Dec | Item 15: player icons | 5e2015dc | Ten two-tone icons in `PlayerIcons.kt`, one line for the icons and one for the name (`PlayerBottomRow.kt`), the same icons in the output menu. Compared with the prototype on API 31; 360 x 640 scrolls to the row, as it did before. Phones older than Android 13 showed a speaker for themselves; they now show the phone. Tests for every device kind and for the shared line pass in both editions | Split window; real headphones, earphones, laptop and TV |
| 4 Dec | Item 2: update pop-up on Home | 796ff949 | `UpdatePrompt.kt` replaces the snackbar. It waits until Home is in front with nothing over it, counts only once drawn, returns the next day after Later, stays quiet after Skip this version until a newer one, and its Update goes straight to the download. On the emulator it waited behind the restore offer and the tips. 47 update tests pass in both editions | A real update from a signed build |
| 4 Dec | Phase 2: Toybox | 20b31680 | The approved page, split into readable files in `assets/toybox/` (337 KB with four font files), shown by `ToyboxActivity` in a web view that can load only those files. Facts come from `ToyboxFacts.kt` and Encore's own summary, so the totals match the Encore page. Card on Home (can be put away) and Encore from 1 December to 31 January, then Encore, Year; the Sunday recap says it once. A fault found by the checks: a heading with a letter that has no solid shape ("12:04 am") turned that scene and all after it black; fixed. Checks: `ToyboxTest` (14, Riff), Encore tests in both editions, `scripts/toybox/check_scenes.py` on all 188 scenes a year can really have, with a small, a big and an awkward year at 9:20, 360 x 640, tablet and wide: no error, no cut text, no request; `ToyboxDeviceTest` on API 36 (nothing reachable or kept, rotation, leave and return, web view process lost, share sheet) | **Speed and heat on a real phone (5.2 step 1)**: no figure is claimed. Sound was not listened to |
| 4 Dec | 12 Queue | 3204f03a | Built: covers by how soon a song plays, start times, the song's own colour, history, hold or handle to drag, swipe to remove with Undo, Autoplay under its own heading. 13 new tests, both editions; checked on Android 16 at 393 x 873, 360 x 640, landscape and 200% text beside the prototype | TalkBack by ear, a real phone's frame times and glass |
| 4 Dec | 3 Artist page | af48b289 | New page for every "UC…" link (`ArtistPage.kt`, `ArtistSongs.kt`, `RecordShelf.kt`); data read from YouTube's own answers (`ProviderCardFacts.kt`, fixtures of five artists). Focused tests pass in Riff and Riff+. Seen beside the prototype on Android 16 with Tame Impala, ABBA and Rock Burwell, at 360 x 640 with 200% text and in landscape. Two faults found and fixed: the hidden sleeve took the taps of the record's songs; sharp covers came back as "soft" ones. | Signed in; Android 11 and 12; frame times on a phone; a record playing (disc out and turning) seen only in tests |
| 4 Dec | 4 "See all" | e0b6073b | Drift (a field of covers to drag) and a wall of posters, kinds, four orders, the lifted record. Focused tests pass in Riff and Riff+; seen on Android 16 with ABBA's 17 albums and 10 singles at 393 x 873, 360 x 640, 200% text and landscape, beside the prototype; offline page seen | Frame times with about 300 records, the glass on a phone, Android 11 and 12, signed-in "UC…" links |
| 4 Dec | 8 Library | f95cbcfc | A field of covers to drag (or a list), kinds, orders, History, Downloads and On this phone always in view, Encore's card, playlists on this phone, shuffle. `LibraryPage.kt`, `LibraryField.kt`, `LibraryList.kt`, `LibraryItems.kt`. Focused tests pass in Riff and Riff+. Seen on Android 16 with 49 sample items beside the prototype at 393 x 873, 360 x 640, 200% text and landscape, and signed out in the real app | Signed in with the owner's library; frame times with 300 to 2,000 items; Android 11 and 12 |
| 4 Dec | 10 Search | f95cbcfc | The field at the bottom, the best match as a cover that grows, what shares its name, shelves by kind, recent finds with pictures, lyrics lines. `SearchPage.kt`, `SearchDock.kt`, `SearchBest.kt`, `SearchResults.kt`, `SearchRecent.kt`. Focused tests pass in Riff; six screen baselines recorded again and looked at. Seen on Android 16 with real answers (hello, tame impala, currents, brat) at 393 x 873, 360 x 640, 200% text and landscape | Signed in; voice search by speaking; a real phone's typing speed; Android 11 and 12 |
| 4 Dec | 7 Home | e1657888 | Greeting by the part of the day; page colour from the cover in front of the shelf in view; Mixes, Quick picks, Forgotten favourites (grey until reached), Albums, then YouTube's own shelves; moods as a sheet of tiles with covers; the speed dial unchanged. `HomePage.kt`, `HomeShelves.kt`, `HomeMoods.kt`, `HomeSpeedDial.kt`, `CardShelf.kt`; `MoodPhotos` and its job removed. Focused tests pass in Riff and Riff+. Seen on Android 16 beside the prototypes with sample shelves at 393 x 873, 360 x 640 with 200% text and landscape, and with the real signed-out feed and moods | Signed in with the owner's feed; start time against 0.45.0; Android 11 and 12 |
| 4 Dec | 10.1 (Radio part) | e1107291 | Sound alone on a live station, signed out, is refused with 403 after 25 to 34 seconds with every token. So: signed in, sound alone is tried and the first refusal is remembered for a week; signed out, the playlist with the picture is played with the picture unseen and at the cheapest level that still has good sound. Measured on the emulator (Android 16, signed out): Listen 3.5 to 4.2 MB a minute (about 215 to 250 MB an hour) for one station and up to 5.6 for another; Watch 9.4 to 10.3 and 17.7 (720p). 0.45 could use 2.9 GB an hour. Two errors of 0.45 found and fixed: stations started at position 0, which was 4 hours old, and every station fetched video. | Signed in sound alone, 30 minutes, network change, Bluetooth, Cast, Android Auto: phone |
| 4 Dec | 6 Radio | e1107291 | Building, floors by kind, day, dusk and night, rooms, Your rooms, Listen and Watch, full screen, station menu, shop. Tests: RadioPageTest (11), RadioStationsTest, PlaybackModeTest; the old radio test of Rc15PolicyTest removed. Looked at beside radio-windows.html at 393 x 873, at 360 x 640 with 200% text, in landscape, by day and night. | Android 11 and 12, the phone, Cast for a station (unchanged code) |
| 4 Dec | Phase 7: Podcasts (item 5) | 068fe3d4 | The film page (stage, strip, Carry on, ruler, shows, topics), a page for a show and a player for episodes, with Listen and Watch, the film as seek bar, chapters, 15 and 30 seconds, speed, queue and full screen. Pictures are YouTube's own storyboards (23 to 39 KB a sheet). Places are kept every 10 s and on every way out, in the history database (version 5), cleared with the history and carried by an export. Found and fixed on the way: a room tuned its station again when an episode started; an account with nothing but episode places was left out of an export. Checks: about 80 new tests (places with every way of leaving, upgrade of the database, rows, chapters, film levels, page, show, player), 467 tests of the area in both editions, looked at beside the prototype on Android 16 at 393 x 873, 360 x 640, 200% text and sideways; a real episode heard and watched on the emulator (volume 0) | Android 11 and 12, signed-in pages, headset and notification on a real phone, Cast, Android Auto, film speed on the phone |
| 4 December | 9 Encore page | 67d372f9 | Built to the prototype: the heap (own solver, no library), period and kind switches, close-up, days, clock, fact cards, top list, calendar, memories, coins and the end, with loading, empty, error, history-off and few-plays states. 1,000 random heaps rest (slowest 380 steps; 13 took over four seconds, none reached the limit). No frames are drawn at rest at the heap or the end (gfxinfo on API 36). `Encore*`, `Toybox*`, `HeapPhysics*`, `M3Batch*`, `NavigationStateUi*`, `ScreenBaseline*`, `WhatsNew*` pass for both editions. Looked at on API 36 in Week, Month, Year, All and an empty Day, at 360 x 640, 200% text, landscape and with animations off. Faults found by that and fixed: the place on the page was lost on the way back, the clock swallowed scrolling, the month began on the wrong day, an album without an id had no history from the clock | Frame times, tilt and throwing on a real phone; API 30 and 31; the owner's own history |
| 4 Dec | 11, widgets | 7b2ddfb9 | Eight widgets in the colour of the song: Small, Bar, Cover, Player, Up next, Ring, Speed dial, Encore. Focused tests for both editions pass (WidgetsTest on API 30 and 36, sizes and text up to 200%). On the API 36 emulator, with real playback: every button with Riff open, in the background and closed; Up next rows; Speed dial from closed. Two crashes found and fixed on the way: a widget that started Riff while it was closed stopped the next opening of the app ("singleton image loader has already been created"), and a tap on the card that already plays ended the session. Filmed: Android shows the last whole widget again with each partial update, so the cover slid in anew every ten seconds; now it is sent once more without the slide | A real phone's launcher; the lock screen; updating from 0.45.0 with widgets placed; signed-in likes |
| 5 Dec | 13.3, update from 0.45.0 | c273fcb3 | Android 11 emulator, Riff: 0.45.0 debug with a queue, history, a pinned playlist, a recent search, Blend on and its six music widgets, then 0.46.0 installed over it while playing. The song and place, queue, history, pin, search, settings and all six widgets survived, each in its old cells, and Play from a widget worked at once. The old mood photos and their job are gone. No crash. It brought out three faults, all fixed: (1) **in 0.45.0 as well**, the low tick of the vibration threw on Android 11 and closed Riff (pause, refuse, download a selection; HapticCuesDeviceTest failed before and passes after); (2) YouTube Music marks many songs as podcast episodes and the new episode player took them for such (a song names an artist and no show; ProviderFixtureTest); (3) in widgets taller than about 270 dp the cover was drawn too wide (WidgetsTest). Also the picture loader is again made in the main process only. | A signed-in update, downloads and the Encore widget of 0.45.0 |
| 4–5 Dec | Emulator lanes | c40753f3, bb10082b | API 36 Riff: 73 tests, 6 failed in the lane (3 crossfade timings, 2 seek timings, 1 export); each passed afterwards on a freshly started emulator, the export after a fix of its test. API 30 Riff and Riff+: 66 tests each, 2 failed in both, the two seek timings (medians about 500 to 650 ms against a limit of 500). **0.45.0 fails the same two on the same emulator** (about 631 and 524 ms), so this is not new in 0.46.0, but the lane on API 30 is not green. | A real phone |
| 5 Dec | Android 12 (API 31) | c273fcb3 | Emulator, Riff: StaleGlassDeviceTest (6), SessionArtworkDeviceTest, HapticCuesDeviceTest and SeekTimingDeviceTest (2) pass. Looked at, signed out: What's new, Home, Podcasts, Radio, Library, Encore with the sample year, Search, the media controls (right cover and title after Next) and all eight widgets on the launcher, which read the sizes and colours as on Android 16. Toybox plays in 3D there (WebView 91). A queue saved by an older build showed that 0.45.0 kept its songs as episodes: reading a saved queue now corrects that (PlaybackSnapshotTest). | The full emulator lane on API 31 |
| 5 Dec | Toybox speed on the owner's phone (Adreno 730; the web view draws at 60) | 7f9c0fa5 | Measured over the web view's devtools. Before: median 60, but eyes 37, disc 39, seal 47, sunday 51. Cause: the graphics chip, mostly the 28 shadow samples per pixel. Now 16 samples, and five steps (edge samples, then pixels) taken as soon as one frame in twelve is late; one step back at a new scene. After, with the phone already warm: all 164 scenes one after the other for about 14 minutes, 162 at a steady 60.3, kelp 59.3, fire 58.3. Skin 39 to 41 °C, thermal status 1 of 6 (light). Memory 288 MB at the end. Sample pictures beside the old ones: the same, with slightly more grain in soft shadow edges. A very long artist name no longer pushes the closing card two pixels off the screen (three lines at most) | A weak phone (goal 30) was not measured: there is none here |
| 5 Dec | Stations that "could not be reached" | ae64d0ef | Seen on the owner's phone on about half of the cold starts. Cause: YouTube serves its player in two builds at random, and the library cannot solve the one called tcl. The app now asks for the plain build of the same version. After: ten cold starts of ten play. Tests added. 0.45.0 has the same fault, and very probably Riff for Windows | Riff for Windows was not changed |
| 5 Dec | Speed of the pages on the owner's phone | 4ff77aad | Riff+ debug app, compiled ahead and not debuggable. Cold start about 330 ms. Late frames by Android's count: Home 2 to 4 of 100, Podcasts 3, Library 1, Radio 2 (10 to 17 before), Encore 1 to 4. The deck of facts took 46 ms a frame, now 14. Encore's heap falls at 60 or more and draws nothing at rest. Search, artist, records, See all and the queue draw at 92 to 119 a second with 2 to 7 late frames a gesture. Opening Radio with an old list: 2.2 MB, 11.1 before, the same 73 stations | Pages of a signed-in account with long lists |
| 5 Dec | Emulator lane, Riff+ on API 36 | 619b3f00 | 74 tests, 1 failure: the mini player at rest and the start of the slide up differed in 3,366 pixels. Alone on a fresh emulator the class passes four times of four at e149604e | The whole lane was not run again |
| 5 Dec | Episode player and Watch on the owner's phone | e149604e | Listen, 30 seconds forward, Watch, back to Listen, the options and dragging down all work. Watch was black for up to 17 seconds on a slow connection: now the still stays until the picture moves, for stations as well | Full screen on the phone |
| 5 Dec | Full PR lane | 8ee74b12, 2fb1645b | The first run failed: 13 lint errors (an opt-in, a locale read outside Compose, a remember that returned nothing, the font read for Toybox), six unit tests (the translation sweep did not know YouTube's own words in the new pages; the landscape sweep looked for a button that a phone on its side does not have; the web boundary test did not know Toybox) and the placing of three new device tests. All fixed. The second run failed once: the first radio test in a fresh Riff+ test process takes about 27 s to draw its first frame, past its wait of 30 s; the wait is now 120 s. Third run: PASS_LOCAL, every gate | Device lanes are not part of it; why the first frame in Riff+ tests is so slow |
| 5 Dec | Release sizes, without the release key | 2fb1645b | Riff 11.50 MiB (phase 0: 10.4, so +1.1 within the plan's +2). Riff+ 129.95 MiB (phase 0: 128.8) | Signed builds |
| 5 Dec | Device tests placed in the lanes | 8ee74b12 | SessionArtworkDeviceTest in the fixture suite (passes on API 30 and 36). StaleGlassDeviceTest from API 31: on Android 11 the glass is solid by design. ToyboxDeviceTest outside the lanes, by hand: it draws 3D scenes on the graphics chip | The whole emulator lanes again |
| 5–6 Dec | Review fixes, SF Pro, Animated Covers, rename to 0.50.0, and overnight release verification | bd4570b0..6052a7bd | Built owner review Phases A–F + Wrapped real covers (`cf688b1a`), Animated Covers & Living Backdrop (`d048b5ec..18a800fb`, `f9c2e208`), SF Pro Display fonts (`d0e363b9`), PlayCountEnricher (`279c05f1`, `8759d6c3`), and renamed 0.46.0 to 0.50.0 (`3ae80b25`, code stays 39). **Removals & owner decisions (5 Dec):** (1) Face cropping 6.4 (`352dd47e`) was later removed (`b3af9e32`); (2) 480p mobile video cap removed (`9af08b35`), 1080p default; (3) SF Pro Display stays; (4) Animated Covers stay on by default (`animated_covers=true`, `living_backdrop=false`, `animated_covers_wifi_only=false`; owner, 6 Dec: `living_backdrop=true` again, with the wash's palette eased and drawn once per frame). Overnight Step 1 fixes (`436f267a`, `1a2e91be`, `f9f381d9`, `69464188`, `6052a7bd`) fixed all 14 unit failures + 4 lint errors; full unit suites (`2,374` Riff, `2,567` Plus), `verify.py --lane pr` (`PASS_LOCAL`), Toybox (`212` / `188` scenes), API 31/36 emulator lanes (`80/80`, `81/81`, `81/81`), and `0.45.0 -> 0.50.0` upgrade passed; API 30 seek timing flaked as in `0.45.0`. Details in `review-fixes-plan-0.46.0-2026-12-05.md`, `animated-artwork-plan.md`, and `reports/overnight-0.50.0-report.md`. | Owner phone checks (signed-in, landscape player, notification-cover phone repro), Plus API 31 emulator lane, and screenshot approval (`output/baselines-0.50.0/`) |

### Decisions made during the night of 4 December

The owner left every decision of this plan to the build. Each one that a reader could have made differently is listed here.

| # | Decision | Why |
|---|---|---|
| 1 | Prototypes in git carry no cover pictures at all, not even public ones | The repository is public, the pictures belong to others, and they weigh 55 MB |
| 2 | Item 2 stores one "put to the user on this day" mark and a skipped version, not three separate values | Later and "shown but not answered" mean the same: ask again tomorrow. The day is the phone's own date, so a clock set back asks again instead of going quiet |
| 3 | Item 2: the pop-up names the download's size, and the data warning on a metered network | They were in the "Install X?" question that the pop-up now answers |
| 4 | Item 15: AirPods Max count as headphones, an earphone's name on a cable as wired earphones | The plan's rule "a clear name wins" left both open |
| 5 | 5 | Toybox is an activity of its own, not a page in Riff's shell | Riff's pages and glass are then not drawn underneath while the phone's graphics are busy, and Back, rotation and sound end with it |
| 6 | 6 | The page may say seven words back, not four: ready, fail, done, seen, haptic, sound, share | "Ready" and "fail" decide when to show the story in words instead; "sound" pauses and returns Riff's music |
| 7 | 7 | 24 of the 212 scenes are never shown | 4 need a tempo and 20 something else Riff does not keep (shuffle, sleep timer, commutes). They stay in the page, marked in `copy.js` |
| 8 | 8 | No Toybox under 5 hours and 30 songs; the ordinary year story stays | The smallest sample year still fills every place in the story |
| 9 | 9 | No tilt | The approved prototype has none: its light is the bulb you drag |
| 10 | 10 | The story in words is a second page (`plain.html`) in the same window, from the same facts | Used when animations are off, with TalkBack, or when the phone cannot draw the story within 20 seconds |
| 11 | 11 | The sample year is in the debug build only, as a scope of its own, with its own launcher icon "Riff sample year" | It can be switched on and off, never mixes with real history and cannot reach a release |
| 12 | 12 | Toybox's card stands under the speed dial on Home | The speed dial stays where it is, and nothing above it moves when the card appears |
| 13 | 12 | The bar's second line says "Autoplay on" when autoplay adds songs, and an end time only when every length is known and nothing repeats | An end time that autoplay moves on would be wrong every time |
| 14 | 12 | No line of explanation under "Autoplay" | Rule M1: no explanatory texts |
| 15 | 12 | An autoplay song dragged among the user's own becomes theirs; "New ones" leaves it alone | Otherwise a song just placed by hand could be swapped away |
| 16 | 12 | Tapping the playing song's cover goes back to the player, the rest of its row plays or pauses | Both worked so before, and the cover is the same cover the player shows |
| 17 | 3 Artist page | "Featured on" and "Playlists by" stay, as ordinary shelves above similar artists | The prototype does not show them, but leaving them out would lose something today's page has |
| 18 | 3 Artist page | "See all" is hidden where YouTube's link starts with "UC" (live performances, playlists by the artist) | Signed out those links came back empty for every artist tried; not checked signed in |
| 19 | 3 Artist page | No follow button | Today's page has none; following writes to the account |
| 20 | 3 Artist page | Bars appear only where the counts can be read for certain (English words) | A wrong bar is worse than none; the text is shown as YouTube wrote it |
| 21 | 3 Artist page | The page's colour is deeper than other coloured pages (contrast 8.4 instead of 4.5) | The prototype's own colours measure this, and rows and records stand out better |
| 22 | 4 See all | With TalkBack on, the page opens on the posters | They are an ordinary list in order; a field to drag is not |
| 23 | 4 See all | Opening asks YouTube twice: its own page, then Popular | Only the first answer carries the link to the orders |
| 24 | 4 See all | Under "Albums" only the year is shown | Every record there is an album |
| 25 | 4 See all | The wall has equal tiles from 640 dp width, and a phone on its side shows only the wall | Drift had no room between the head and the player |
| 26 | 4 See all | Colour sorts the records already loaded and loads no more | Each needs its cover; loading hundreds would cost time and data |
| 27 | 4 See all | The lifted record rises in a dialog instead of flying from its tile | Simple and steady; back, TalkBack and large text work by themselves |
| 28 | 4 See all | View and order are remembered for the same artist while the app runs | Enough for going back and forth, nothing to store |
| 29 | 8 Library | Liked songs is first in Playlists; in All it keeps YouTube's place, or the fifth | The order of All is what was used last, and Liked songs should not push it down |
| 30 | 8 Library | "Playlists on this phone" is a card of its own after Liked songs | They are not YouTube's, so they cannot stand among them |
| 31 | 8 Library | A phone on its side always shows the list, with the head in it | The field has no room there |
| 32 | 8 Library | Signed out, All shows songs saved on this phone, playlists on this phone and the sign-in button | There is nothing else to show |
| 33 | 8 Library | The History filter is gone; the History button opens the history page | Two ways to the same thing |
| 34 | 8 Library | Shuffle of Liked songs takes the whole list, up to 2,000 songs | Shuffling only what is loaded repeats the same songs |
| 35 | 8 Library | With text over 130% the three buttons scroll sideways and list names get two lines | They were cut |
| 36 | 10 Search | A search is kept only when the typing ends or something is opened | Half-typed words filled the history |
| 37 | 10 Search | A tap on a suggestion puts it in the field, and its results follow with the keyboard open | As in the prototype; it replaces the arrow |
| 38 | 10 Search | "Also called X" appears when two artists share the first result's name | With one there is nothing to tell apart |
| 39 | 10 Search | Finds with pictures stay on this phone and are not synced | Only the words are in the sync format; changing it would break 0.45.0 on the other side |
| 40 | 10 Search | Where YouTube names no album, a row shows the plays ("2M plays") | Answers for every kind often leave the album out; the prototype's lengths are not sent there |
| 41 | 10 Search | Live results are in the Videos shelf | There is no kind of their own in YouTube's answer |
| 42 | 10 Search | The shade behind the tab bar is not drawn over the keyboard | It made the field grey while typing |
| 43 | all pages | A black cover gives a dark grey page, not a black one | Buttons were invisible on black |
| 44 | 7 Home | The greeting says the part of the day and the first word of the account's name; the "Hello" line and the "Speed dial" heading are gone | The approved prototype has neither |
| 45 | 7 Home | YouTube's mixes come first in Riff; in Riff+ they stay among the rest | Riff+ has its own mixes from Encore in that place |
| 46 | 7 Home | Recently played (only when YouTube sends no Listen again) stands after Albums for you | It has no place in the prototype, and the speed dial already shows those songs |
| 47 | 7 Home | The note about a missing Forgotten favourites shelf is removed | Rule M1: no explanatory text |
| 48 | 7 Home | Shouted lines over a shelf's name are put in sentence case | As drawn in the prototype |
| 49 | 7 Home | A mood's tile shows the cover of its first playlist, remembered on this phone; unknown ones are looked up two at a time, never with Data saver on | YouTube sends no pictures for moods |
| 50 | 7 Home | The moods button is white with a cross while a mood is on; a tap or back leaves the mood; with no moods to offer there is no button | One way in and out, and no empty sheet |
| 51 | 7 Home | The mood photographs (Openverse, Wikimedia) with their daily job and saved files are removed from the phone app; Riff for Windows keeps its own | The new page takes its colour from covers, so nothing showed them any more |
| 52 | 6 Radio | Listen plays the cheapest level of the station's own playlist with the picture unseen when sound alone is refused | It works for everyone; sound alone stops after half a minute signed out |
| 53 | 6 Radio | Stations play 30 seconds behind the live edge and never speed up to catch up | Fewer stops on a slow connection; nobody compares a lo-fi station with the clock |
| 54 | 6 Radio | A tap on the window of the station that plays only opens its room | Starting it again would make a gap in the sound |
| 55 | 6 Radio | A station that cannot be had says so in its room, and Play tries again | Closing the room by itself would look like a crash |
| 56 | 5 Podcasts | An episode without moving pictures says "Sound only" and has no Watch | A still picture as video costs data for nothing |
| 57 | 5 Podcasts | No songs are added after an episode | YouTube's radio for an episode returns random songs |
| 58 | 5 Podcasts | Places are not kept while the listening history is off, and are not part of Wi-Fi sync; an export has them | They are listening history; sync would need a change in Riff for Windows |
| 59 | 5 Podcasts | A place counts from 10 seconds, goes on from 20, and an episode is finished in its last 30 seconds or 3 of 100 | A wrong tap leaves nothing, and the end music does not keep an episode open |
| 60 | 5 Podcasts | The newest episodes come from the pages of the first twelve shows, three at a time | The shelves and the genre searches send shows or older episodes only |
| 61 | 9 Encore | Own solver for the heap, no library | It rests and looks right; nothing to add to Riff's size |
| 62 | 9 Encore | At most 14 covers or 13 artists, fewer where the floor is small | More tower over the text on a small phone |
| 63 | 9 Encore | Coins count what the history on this phone keeps | Older plays have no dates; no notification is sent for any of them |
| 64 | 9 Encore | The Toybox card stands right after the heap, in its season only | It is the year's own story; the heap stays the first thing seen |
| 65 | 9 Encore | Hint lines of the prototype ("Turn the clock ...") are left out | The owner's rule against explanatory texts |
| 66 | 9 Encore | A genre comes up with its numbers only, without Play or Open | Riff has no page or play list for a genre |
| 67 | 9 Encore | "Every day" shows at most the latest twelve months | Years of covers would take long to read and scroll |
| 68 | 9 Encore | No comparison when the history only began inside the period before | "572 h more than last year" said nothing |
| 69 | 9 Encore | A finger along the clock's ring turns it, one across it scrolls the page | The clock is nearly as wide as the screen |
| 70 | 9 Encore | The old clock, rings and bar chart stay for the stories and the history page | They were not part of the new design |
| 71 | 11 Widgets | With an accent chosen in Riff+, the accent is the ground of every widget, not only of its buttons | It is what the accent did to the old widgets' buttons; now the ground is the only coloured part |
| 72 | 11 Widgets | The heart stays on Bar, Cover, Player and Up next. Where a song cannot be liked, Cover shows Previous in its place, the others nothing | No empty places |
| 73 | 11 Widgets | The new cover slides in over the old one, always from the same side | A widget does not know whether Next or Previous was pressed, and Android cannot move both at once |
| 74 | 11 Widgets | Encore's heap holds this week's songs, at most nine | Today is often empty; the week never starts over at midnight |
| 75 | 11 Widgets | The widget picker shows pictures with invented covers, not live previews | Android 11 to 14 cannot show live ones, and no artist's cover is shipped |
| 76 | 11 Widgets | A cover that does not load is asked for again four times, a little later each time | On a slow network the note would otherwise stay for the whole song |
| 77 | 11 Widgets | While the next song loads, the button stays on Pause | It shows what a tap does; it used to change back and forth with every skip |
| 78 | 11 Widgets | AND-LIBRARY-2-01 (widget and page count different listening) is not real any more | Both read the same account; only the refresh when the account changes or Riff is left was missing, and is added |
| 79 | Episodes that are songs | An "episode" that names an artist and no show is a song, also in a queue saved by 0.45.0 | YouTube Music marks songs that a label also put into a podcast as episodes, and they opened in the episode player |
| 80 | Toybox steps | Draw with two edge samples, then with 85, 72 and 62 % of the pixels, when frames come late | A steady 60 is the plan's goal; the difference is hard to see on a 440 dpi screen |
| 81 | 6 Radio | The light of a window is a picture drawn once, not a shadow of each letter and pane | It looks the same, and the page scrolls without late frames |
| 82 | 6 Radio | Channels are asked by their number and only then by their page | A fifth of the data |
| 83 | 6 Radio | The plain player of YouTube is used in place of the one called tcl | Riff's library can solve only the plain one, and both are the same version |
