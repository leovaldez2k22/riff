# Phase 4 questions for the owner

## Gate G2 report (17 November 2026, sixth run)

**Step 21 is largely in, Steps 1–20 and 22–24 are in the tree, and the old glass is gone.** G2's physical screen pass is
still the owner's; nothing was pushed, published or opened as a PR.

### Each item

1. **Old-glass migration — done.** Every production surface now draws through the Step 2 kit (`RiffGlassRole`), including
   the headphone card, provider tile, context menu, drag-and-drop target, selection bar, Account, Now Playing, Scrobbling
   and Settings. The old `GlassControls`, `GlassSegmented`, `TabLens`, `NavigationLens` and `RiffGlassPanel` files were
   deleted once `git grep` found no use.
2. **Step 21 — partly done.** The shared `RiffGlassDialog` (Enter confirms, Esc cancels, soft-red destructive, Cancel
   left) replaced the playlist-delete and Account sign-out confirmations. The notice is one `RiffNotice` pill (4 s, 6 s
   with Undo, pause on hover, M54). Sing shows the brief's three states and a pink preparation bar with Stop. The
   selection bar is a `Chrome` glass pill above the player bar with pink selection boxes; sleep has the 5–90 minute
   choices plus track/queue choices; speed uses the liquid segmented control; M4A gates the conversion behind its switch.
   **Not done:** the Cast sheet (there is no Cast discovery), the single "Add to playlist" sub-menu (the two playlist
   actions stay), menu-anchored sheet presentation, and the M51/M53 strips. `SheetsTest` and `NoticeTest`'s timing cases
   are not all added; `NoticeTest`, `GlassDialogTest`, `M4aExportUiTest` and the selection tests pass.
3. **Step 19 Account and Settings — done for the frame; the deep list is not.** The Account page has the 720 dp reading
   column and the phone's signed-out wording; the cards rise in. The six Settings tiles are tinted **above** the glass,
   not flat grey, and the page now draws the shell glow. Saved accounts and the full bento/M4–M5 section transitions
   remain a later phase.
4. **Step 20 shortcuts — done.** Shortcuts are key caps in two 760 dp columns with no label cut off.
5. **Step 22 states — mostly done.** Home, Library, Collection, Search, Podcasts/Radio, Encore, Downloads and the account
   library have skeletons in their real layouts. Empty, offline and failed states are wired on Home, Collection, the
   catalogue/public feeds, Encore, Search's no-results, Downloads and the account library. Library's Podcasts/History
   notes and the queue's empty line still use plain text.
6. **Glow on non-colour pages — it was the gallery harness.** Settings, Shortcuts and Encore were rendered on a plain ink
   Box; their galleries now wrap them in `RiffShellSurface`, which is what the app already does. The pages themselves
   were not missing the shell.
7. **Deferred parts — not done.** Discover is still needed as the only page `BrowseProvider` can open; `ImmersiveSplit`
   was not lifted out of the full player because its artwork morph is the risk the brief names; Import and Blend keep
   their working old layouts. All three are recorded below.
8. **Step 23 — done** except physical frame timing: the full G1–G53 and M1–M59 tables are in
   `phase4-glass-audit.md` / `phase4-motion-audit.md`, both lint baselines are empty, `MotionLintTest` and
   `DesignLintTest` pass, and the Kyant reader-count check covers the leak. No hardware frame time is claimed.
9. **Step 24 — done for retirement and the lane; tuning images not rendered.** The old glass objects, shader, lens and
   Riff-drawn recording layer are deleted. The final lane is green. The eight `24-tuning/Tuning-*` images were not
   rendered; the roles were tuned in Steps 2/4 and this is named as open rather than claimed.

### The old-glass grep

`git grep -l -e "riffGlass(GlassRole" -e riffGlassPanel -e GlassSegmented -e TabLens -e GlassPiece -e DesktopLens
-- desktop/src/main` returns **no files**. The new sidebar lens is `RiffSidebarLens`; its lowercase `tabLensStep` helper
does not match the requested patterns.

### Commits and verification

- **Last code commit:** `49b7732`; this report is committed immediately after it.
- **Lane:** PASS_LOCAL — **1,430 tests / 288 suites**, zero failures, one deliberate skip (`KyantSpikeTimingTest`),
  provider-jvm PASS, source-drift PASS.
- **Nothing was pushed.**

### Gallery

Folders: `artifacts/desktop/gallery/phase4/02-glass-kit` through `24-tuning` (the tuning folder is absent). The twelve
images that best show the whole app:

- `02-glass-kit/Roles-Full-1440x900-1.0.png`
- `05b-glow/Glow-Night-vs-reference.png`
- `08-full-player/Player-Dark-1440x900-1.0.png`
- `09-player-panels/Panel-Queue-Dark-1440x900-1.0.png`
- `11-home/Home-Dark-1440x900-1.0.png`
- `12-search/Search-Results-1440x1200-1.0.png`
- `14-library/Library-All-Dark-1440x950-1.0.png`
- `15-collections/Playlist-Bright-1440x900-1.0.png`
- `17-downloads/Downloads-Dark-1440x900-1.0.png`
- `18-encore/Encore-Top-Dark-1440x1000-1.0.png`
- `19-account-settings/Settings-Home-Dark-1440x1000-1.0.png`
- `20-menus/Shortcuts-1200x900-1.0.png`

Also checked this pass: `21-dialogs-sheets/Dialog-Delete-Dark`, `Notice-Undo`, `Sing-1..3` and `Selection`;
`22-states/Loading-Home`, `Loading-Library`, `Loading-Collection`, `Empty-Search`, `Empty-Encore`, `Offline`,
`Failed-Retry`, `Failed-SignIn`; `19-account-settings/Settings-Home-{Dark,White}` and `Settings-Moods-Open`.

### Owner screen checks, in order

1. **Home:** chips, speed dial, mood photo, tiles, hover play, and the shell glow behind the page.
2. **Sidebar:** width to the narrow rail; the lens on the open page; search drop-down (arrows, Enter, Esc twice).
3. **Search results:** chips, top card, shelves; an empty query's no-results state.
4. **Library:** chips, shortcut cards, sort headers, glass header; the Podcasts/History notes.
5. **Playlist, album and artist pages:** split layout, over-cover block, search/sort, stacked layout, artist photo.
6. **Downloads:** header, Pending count, four statuses and their actions, empty state.
7. **Encore:** period switch, counting number, peak hours, lower cards, quiet-history state.
8. **Settings:** tile tints, Moods opening, a section, Account (sign out asks in the new dialog), Diagnostics, About.
9. **Shortcut panel (?):** key caps, two columns, no truncation; hover a toolbar button for its tooltip.
10. **Selection and notices:** tick two rows (pink boxes), the bar above the player, Escape clears; a download removal's
    notice and its pink Undo.
11. **Sing:** open from the bar; Prepare this song, the progress bar and Stop, then Vocals off.
12. **Player:** open and close the full player and check the artwork morph is unchanged; the queue, lyrics and DJ panels.

### Open questions, most important first

1. **Step 21 leftovers:** Cast has no discovery in this build, so it remains the "not available on this PC" notice; the
   selection bar keeps separate local/account playlist actions rather than one sub-menu; the sheets are not yet anchored
   from the … rows; the M51/M53 motion strips and the full `SheetsTest` are missing.
2. **Step 24 tuning images and G2 acceptance:** the eight `24-tuning` images were not rendered, and no physical screen
   pass has been done. The lint baselines are empty and the lane is green, but the gate is the owner's screen check.
3. **The three deferred follow-ups:** removing Discover now that the collection pages exist; sharing `ImmersiveSplit`
   with the full player without touching its morph; restyling Import and Blend into the new cards/drop zones.
4. **Account and Settings depth:** saved accounts on the Account page and the full bento/M4–M5 section transitions are
   still the phone-only level.
5. **Song menu and tooltips:** the grouped four-section song menu and tooltips on every icon-only button are not built.
6. **Earlier provider and page notes:** the artist photo, Subscribe, missing artist shelves, Library Encore time,
   Podcasts/History data, provider search filters, podcast category feed, Encore's shelves, and the tray/mini-player G1
   questions all remain as written in the sections below.
7. **Nothing was pushed.**

---

The overnight run of 15–16 November 2026 builds Phase 4 while the owner sleeps. This file holds every decision the
briefs leave open and every place a brief said "stop and ask". Each entry says the step, the question, what I found, the
options and what I did meanwhile. Owner gate G1 after Step 10 and gate G2 after Step 24 are entries here too.

The morning report is written at the top of this file when the run ends.

## Owner's answers, 16 November 2026 (morning)

- **Like: heart** (not the phone's star). Change `RiffIcons.like` / `likeFilled` to a heart everywhere: player bar, full player, mini-player, tray menu, song rows. `RiffHeartPaths.kt` already exists; use it.
- **Menus' frost: keep as it is.** Leave `RiffGlassRoles.menuBlur` at 22 dp.
- **Switch: draggable.** Wire the thumb's drag as on the phone's `GlassSwitch` (drag across to toggle, release past half-way decides), through a callback on `SwitchFace`, touching only the kit, not the screens. Mark the drag `// motion: gesture`. Add a test.

- **Background: it changes by itself** (owner, 16 Nov). The plum isn't fixed. Build [Step 5b, the living background glow](phase4-briefs/05b-R4.5b-living-glow.md): time of day, day of year, the playing song, the Home mood and pausing decide the glow. The "Answered" plum note in Step 5 below is replaced by Step 5b.

Do the first three in one commit, then Step 5b, then Step 6.

## Owner's review fixes, 16 November 2026 (evening)

Claude reviewed the gallery images for Steps 5b–9 with the owner. **Do these first, before finishing Step 9 or starting Step 10.** One commit per item is fine. Re-render the named images and check them.

1. **The glow is far too faint.** In `05b-glow/Glow-Night-vs-reference.png`, the reference has a strong plum-to-violet glow across the top third and a plum-tinted sidebar; ours is barely tinted. Raise the glow's strength until the Night render matches the reference side by side: the phone's `AmbientBackdrop` alphas (0.74 / 0.42 / 0.62 / 0.58 / 0.36) are the floor, not the ceiling. Lower the artwork mesh's opacity further if it's washing the glow out. Keep the 4.6:1 contrast guard, which raises the scrim only where text would fail. Re-render every `05b-glow` image and the comparison, and say in the notes what you changed.
2. **The sidebar may highlight the wrong page.** In `09-player-panels/Frame-NoInspector-1440x900-1.0.png` the route is Library, but the lens and the highlight are on Home. Find out whether the sidebar reads the wrong route, whether the lens keeps its first position, or whether the gallery snapshot is the cause. Fix the real cause; if it's a real bug, add a test that the lens is on Library when Library is open (and on Library for Downloads, Encore and Import, per Step 6).
3. **Sing and Lyrics share one icon** in the player bar's right group. Give Sing its own icon: the phone's Sing icon if it has one (search the phone's icon files on `kyant-phase6`), otherwise a microphone. Keep the order: volume, lyrics, repeat, shuffle, Sing.
4. **The full player's round buttons read as solid black, not glass.** Like, …, This PC, Cast, and the lyrics, queue and mini-player circles look like opaque near-black discs, and the close circle is navy blue on the pink. They're the `Pill` role: over the player's colour, they should look like clear glass tinted by the page colour.
   - Check that the role isn't adding a dark tint or falling back to Solid in the overlay (the overlay may not be reading the Kyant layer; see Step 2's null-backdrop fallback).
   - Check that the lens's vibrancy isn't turning the close button blue.
   - Render the full player over a real-looking artwork (a gradient or photo-like test image, not a flat colour, so the glass has something to bend), as `08-full-player/Player-Glass-Check.png`.
   - If they still read as solid, write down what you found.
5. **The seek-bar lyric overlaps the play button** (your question 2): place the bubble above the cursor's position, clamped to the bar's ends, and high enough to clear the play circle. That's R3.17's intent ("floats above the cursor"). Re-render `07-player-bar/Bar-Seek-Lyric`.
6. **The account shows its initial instead of the picture** (your question 6): use the signed-in picture when the account has one cached locally (no new request); keep the initial otherwise.

7. **The volume pill is off-centre** (owner). Measured in `07-player-bar/Volume-Open-Dark-960x640-1.0.png`: the speaker icon's centre is at x ≈ 786, and the slider, thumb and "60 %" sit at x ≈ 782–785 (lined up with the icon). But the pill's glass body runs from about x 767 to 821 (centre ≈ 794), so the pill sits about 9 px to the right of its own contents and of the icon. There's also a shadow on the right edge only (to x 828). Fix it so the pill, the slider, the thumb and the percentage share one centre line straight above the speaker icon. The likely cause is the pop-up's placement adding an offset (the 12 dp margin clamp, or an anchor rect that includes the icon button's padding on one side), or the pill's content being start-aligned inside a wider box. Centre the shadow too. Add a test that the pill's centre x equals the speaker icon's centre x (±1 px) and the slider's centre x equals the pill's. Re-render the image.


**Done, 16 November 2026 (evening):**

1. **Glow strength - done `e54eeb4`.** The drawing alphas are now `GlowAlpha` top 1.0 / middle 0.9 / accent 1.0 / right
   0.95 / veil 0.75 (up from 0.74 / 0.42 / 0.62 / 0.58 / 0.36), the vertical glow reaches 68 % of the height, and the
   artwork mesh fell from 0.42 to 0.14 so it no longer washes the colour out. The 4.6:1 guard uses the same alphas and
   still darkens only the palettes that fail; `LivingGlow` keeps the chosen palette as `source` so the tests and the mood
   rules compare the unguarded choice. `05b-glow` and the comparison are re-rendered: the top third is now plum-to-violet
   and the sidebar carries the tint, though the reference's sidebar is a flat purple panel rather than glass, so ours
   stays darker there by design.
2. **Sidebar highlight - done `8bf327d`.** The real cause was `boundsInParent()` on rows inside the lazy list: each row's
   parent is its own item slot, so every row reported a rect at the top and the lens always sat on Home. Rows now report
   window bounds and the lens translates them into the list's own space. `SidebarTest.theLensIsOnLibrary...` asserts the
   lens sits on the Library row for Library and for Downloads, Encore and Import.
3. **Sing's icon - done `295918f`.** `RiffIcons.Sing` is Material rounded's microphone; the bar keeps volume, lyrics,
   repeat, shuffle, Sing in that order.
4. **The player's round buttons - done `0628e19`.** The overlay now records its own colour and artwork as a Kyant backdrop
   source and re-provides the backdrop to its controls, so the `Pill` glass bends the player instead of the dark page
   underneath (the close circle's navy was the page's blue showing through). `08-full-player/Player-Glass-Check.png`
   renders the player over a warm-to-violet gradient: the circles are clear tinted glass and This PC/Cast too.
5. **The seek lyric - done `1912c06`.** A drag reports the cursor's window position; the bar floats the line above the
   bar itself, following the cursor and clamped to its ends, so it clears the play circle. The in-place line is used only
   when no external reporter is given (the full player keeps it). `07-player-bar/Bar-Seek-Lyric` re-rendered.
6. **The account picture - done `764d64d`.** `ArtworkRepository.cachedKeyForUrl` reads only the existing art-url reference
   and metadata (no request); the sidebar draws that cached bitmap and the initial otherwise. `AccountAvatarTest` proves a
   cached avatar is found and an uncached one makes no fetch.
7. **The volume pill - done `8c83ae7`.** The anchor is now widened to the pill's 52 dp around the speaker icon's centre
   (the pop-up aligns to the anchor's left, so a 36 dp anchor put the pill 8 px right). The pill's column also fills its
   width so its contents centre. `VolumePillTest` asserts the pill's centre equals the icon's and the slider's equals the
   pill's within 1 px; `Volume-Open-Dark` re-rendered.

## Owner, 16 November (night): G1 deferred, fixes later

The owner hasn't approved the frame yet, but wants the pages built first; all frame fixes come later, in one batch. **Don't stop at G1. Continue with Step 11.** Don't work on the items below now; they're recorded so they aren't lost.

- **The glow's colour is off.** Brightness is now close to the reference, but the hue isn't: the top middle measures `#1D0F1F` (reference `#1A0D30`) and the top right `#22151E` (reference `#162545`). Ours stays warm maroon across; the reference turns cool blue-violet on the right. The pink test song's tint is the likely cause.
- **The expanded mini-player is messy.** It shows "No lyrics found" and Retry together with a lyric line, the artwork area is a flat block, and there are two arrow buttons in different corners.
- **The three G1 questions stay open:** the tray menu (native or glass), the mini-player (separate window or the main window resized), and the mini-player's buttons not being glass.

## Owner gate G1 (after Step 10)

**Reached 16 November 2026, evening.** Steps 5b-10 are committed; the seven review fixes are above. Per the run's
instruction I am not stopping here: Step 11 is next, and this entry is the gate the owner can review when they read it.

- **Folders:** `artifacts/desktop/gallery/phase4/05-shell` to `phase4/10-mini-tray`.
- **The five images that best show the frame:**
  - `phase4/05-shell/Frame-Home-Dark-1440x900-1.0.png`
  - `phase4/07-player-bar/Volume-Open-Dark-960x640-1.0.png`
  - `phase4/08-full-player/Player-Dark-1440x900-1.0.png`
  - `phase4/09-player-panels/Panel-Queue-Dark-1440x900-1.0.png`
  - `phase4/10-mini-tray/Mini-Compact-Dark-360x132-2.0.png`
- **Also asked at this gate:**
  - **Star or heart for like.** Answered 16 November: heart, now everywhere (`RiffIcons.like/likeFilled`, `RiffLikeIcon`).
  - **The tray menu's path.** **Kept native (AWT `PopupMenu`).** The vision's Compose glass menu at the cursor needs an
    undecorated transparent always-on-top window opened from a tray event on another thread; it was not built in this
    run. The native menu now carries the same rows in the brief's order (song, Like, Previous, Play/Pause, Next, Repeat,
    Open Riff, Mini-player, Sleep timer, Quit) with the tooltip "Riff · title — artist" cut to 127 characters. If you
    want the glass menu, it is a self-contained follow-up (the tray's own blurred artwork backdrop, a small window at the
    cursor, focus loss closes it).
  - **Is the mini-player a separate window?** **No: it is the main window resized** (`WindowMode.MiniCompact/Expanded`),
    its size and position remembered by the existing window-state manager. The vision asks for a separate always-on-top
    window; that is a real architectural change (a second `Window` with its own scene, sharing the host) and I did not
    take it without your answer. The mini's own Kyant backdrop source was also dropped after it made the offscreen test
    process overflow its stack; the mini keeps the tone background and the shell's glass.
  - **The sleep timer's sheet.** The tray's Sleep timer and the player's menu row open Settings, where today's
    `SleepTimerTools` live; Step 21 restyles the sheets.




### Step 12 - search chips, the missing top result, and the narrow box

- **The provider's filter names.** The desktop provider parses search cards but no filter list, so the results page's
  chips are the kinds the returned cards actually have (plus Lyrics, Riff's own mode), which follows the provider rather
  than a fixed list. If you want the phone's exact filter row even when a kind has no results, the provider needs to
  return its filter list; that is a provider change, not a UI one.
- **No top result.** If YouTube sends no top result, the page omits the top card instead of promoting the first row, as
  the brief's stop-and-ask asks. Say if the first result should stand in.
- **The narrow sidebar's search icon** still widens the sidebar and focuses the same box, rather than opening a panel
  with its own text field inside the rail. The behaviour is reachable; the panel-with-its-own-field variant is not built.
- **The past-search close appears on hover.** The dropdown's rows rise once and never re-stagger (M52), and the highlight
  is one wash that glides between rows; both are checked in the images.

### Step 13 - Discover removal waits for the collection routes

**Blocked part.** `WorkspaceRoute.Discover` and `CatalogBrowserStage.kt` cannot go yet: `DesktopCommand.BrowseProvider`
is the only way to open a provider album, artist, playlist or podcast tile today, and it is used by Home's and
CatalogPage's "See all", the sidebar's account playlists, and the collection tiles in Search. Removing the route now
would break all of those. Steps 15 and 16 add AlbumDetail, ArtistDetail and PlaylistDetail routes; after they can take
those cards, Discover and CatalogBrowserStage can be deleted and the saved-route test added. Meanwhile Step 13's pages
are built and tested and the route still works as before.

**Podcast chips have one feed.** The desktop public-feed controller sends a single personalised podcast feed; the
category is part of the cache key but the provider does not use it, so choosing "Tech" reloads the same feed. The chips
are drawn exactly as the phone lists them. If category filtering matters, the provider needs a category-aware podcast
request (for example YouTube's browse filter), which is a provider change.

### Step 11 - the images call the covers Bright, Dark and White

The three Home images are named for the cover colour behind the shell, as the earlier galleries are; the glow now
dominates at the owner's requested strength, so the three look close. The mood photo image uses a generated landscape
written to a temporary folder because the gallery cannot go online; the app itself only reads the provider's photo.


### Step 14 - Library's Encore time, Podcasts and History

- **Encore's this-week time is not on the card.** The Library stage is handed the catalog, downloads and account library
  but no Encore statistics, so the shortcut says "What you came back to" without "6 h 12 min". Wiring it means passing a
  week total (or the Encore data source) into `LibraryScreenState`; I did not invent a number. Say if the card should
  read the total itself.
- **Podcasts and History tabs are empty** because the desktop account library has no Podcasts page and the local library
  keeps no play-history list (history lives in Encore). Both say so instead of showing invented rows. The tabs exist
  because the phone's chips list them.
- **Account is no longer a Library chip.** The phone's chips have no Account tab, so the account library now feeds All,
  Liked songs, Albums and Artists; the account connection UI remains on the Account page in the sidebar. If the account
  sync controls that lived in the old Account tab should stay reachable from Library, say where.


### Step 15 - the shared split with the full player

The colour page uses its own 9:7 split implementation. Step 8's full player has a morph-specific split (its artwork
moves between the bar's rect and the square while the overlay opens), and lifting a single `ImmersiveSplit` out of both
without changing the morph's geometry is a bigger refactor than the page itself. The collection page is complete and
tested; the player keeps its split and its images are unchanged. Say if you want that extraction done as its own pass.


### Step 16 - the artist photo, Subscribe, and the missing shelves

- **No separate artist photograph.** The desktop provider sends the artist's tracks, albums and related artists, but no
  header photo; the page uses the best available artwork (the first track's) as the half-screen image. It is real data
  and fades correctly, but it is not a portrait. If you want portraits, the provider needs an artist-photo request.
- **Subscribe has no command.** This build has no account subscribe/unsubscribe action, so the Subscribe pill asks first
  and then says the desktop build cannot write it; it is disabled when signed out. The phone writes it on the account.
- **Singles, Videos and a fan list are not sent** by the provider's artist response. Those shelves are omitted rather
  than invented; Top songs and Albums are shown.


### Step 17 - Import and Blend are still on their old layouts

Downloads is rebuilt and checked. Import's explanation/drop zone/review/saved three-step layout and Blend's two-card
page were not rebuilt in this run; their current `ImportStage`, `BlendPanel` and tests still work, and Blend still opens
from Library's old header wiring rather than the new Playlists row. If those two need the new cards and drop zones
before the release, they are self-contained follow-ups on top of the same `riffGlass` kit.
## Open questions

### Step 2 – two gallery adaptations and one token gap

- **The gallery's Chrome sample is 440 dp wide, not the brief's 600 dp.** Three 480 dp columns fill the 1440-wide image
  the brief asks for, and a 600 dp pill cannot fit in a 480 dp column. Options: a wider image (e.g. 1920), rows instead
  of columns, or keep 440. I kept 440 so the brief's three-column layout and image size both hold.
- **The role columns draw fine white lines over the shell backdrop.** Without them a flat cover colour gives a lens
  nothing to bend, so Full and Frost looked identical. The lines are the phone's own proof-pattern idea (`RiffKyantGlass`
  moving stripes). Options: keep, or render a separate "lens proof" image with the pattern and the plain roles image
  without. I kept them on both.
- **`RiffMenu.blur` was missing from the generated token file.** The phone's `RiffMenu` has `blur = 22.dp`; the desktop
  `CanonicalTokens.kt` (generated, read-only) does not. I added `RiffGlassRoles.menuBlur = 22.dp` rather than editing a
  generated file. If the generator is changed later, move it back onto `RiffMenu`.

### Step 3 – pop-up host: three notes, no blockers

- **Path A worked, so no adapter was written.** Compose Desktop's `Popup` draws in the same scene as the stage, so
  Kyant's `LayerBackdrop` recorded from the stage lines up under it. The spike image is `Spike-Popup.png`; the status
  file records the finding.
- **A menu's frost looks lighter than a dialog's at the same 22 dp.** Both call the phone's `blur(22 dp)` unchanged; Kyant
  blurs in the pop-up layer's own space, and the full-window dialog layer is much larger than a 290 dp menu layer. I kept
  the phone's value rather than inventing a per-role multiplier. Question for the owner: if menus read as too clear on
  the desktop, raise `RiffGlassRoles.menuBlur` (22 → 28–32 dp) in one place; no other change is needed.
- **The gallery's Home page is the fixture library's five songs, not a signed-in Home feed.** Using the real Home screen
  would need the provider fixture host and would show invented "signed-in" rows; the brief only needs shelves the glass
  can bend and blur. The two shelves are titled "Evening rotation" and "Made for you" and use `FixtureTracks` titles and
  artists, so no data is invented.

### Step 4 – liquid controls: four notes

- **The switch thumb's drag is not wired.** The phone's `GlassSwitch` can be dragged across when it gets an
  `onCheckedChange` callback; the desktop kit's `SwitchFace(checked)` has none, and `RiffSwitchRow`'s `toggleable` owns
  the tap. Adding a callback to `SwitchFace` would touch only `RiffInputs.kt`, not the screens. Question: wire the drag,
  or keep the tap-only thumb the desktop has always had? I kept the tap.
- **The chip group's lens is hidden at rest behind the selected chip's white face.** That is the phone's layering (the
  face is drawn above the glass, rule 16), so the lens is only visible *between* chips during a glide. Options: keep, or
  draw the face on the lens itself (which would put it under the chips' glass). I kept the phone's order.
- **The tab lens reads its own recorded panel.** A clear `Control` lens over the shell's dark readability scrim bends
  nothing and nearly disappears; the strip therefore records a rose-to-blue panel into a local `RiffBackdrop` and gives
  the lens a light face. Step 6 will do the same for the sidebar. If the owner wants the sidebar's selection to be a
  plain tinted pill instead, that is a one-line change in `RiffTabLens`.
- **`Controls-Reduced.png` is rendered too.** The brief names Full, Frost and Solid; the gallery also writes Reduced
  (the fourth quality) for completeness, as Step 2 did with its role images.

### Step 5 – title bar, gradient and the plum (one blocker)

- **The plum colour is missing.** The vision's background is "dark plum, from the owner's reference picture of Home"; that
  picture is not in the repository (only `references/R01–R04` and `docs/desktop/baselines/`). The brief says to stop and
  ask rather than guess a colour, so the page keeps `RiffColors.ink` and no `RiffColors.plum` was added. Question: send
  the reference, or give the hex. Everything else in Step 5 is built.

**Answered 16 November 2026 (owner).** The owner's Home reference is now in the repository:
[references/home-reference-2026-11-16.webp](references/home-reference-2026-11-16.webp) (2000 × 1422). Sampled from it:

| Where | Colour |
|---|---|
| Top left, behind "Home" | `#291339` |
| Top middle | `#1A0D30` |
| Top right (a cooler blue-violet) | `#162545` |
| Below the speed dial, right edge | `#03060B` |
| Bottom | `#000000` |

So the "plum" is not a flat page colour: it is a glow across the top third of the window, plum on the left shading to blue-violet on the right, fading to near-black by about 30 % of the height. Build it that way: `RiffColors.plum = #1A0D30` as the base glow colour, `plumWarm = #291339` and `plumCool = #162545` for the two ends, drawn as a soft gradient behind the top of the stage, under the artwork mesh's scrim, fading to the existing ink by 30 % of the window's height. The Solid quality uses the same gradient. Sample the image again yourself if you need more points (`python -I` with Pillow). Then mark Step 5 done and continue with Step 6.

**Built as Step 5b (owner, 16 November: the glow changes by itself).** `ui/theme/LivingGlow.kt` holds the rule; the
`RiffColors` plum constants were not added because the glow uses `AmbientPalette` colours and the palette 1 values
(`#291339 / #1A0D30 / #162545`) directly, which is what the brief asks. Two notes:
- **The readability guard darkens a palette only when the 4.6 : 1 rule needs it.** One phone palette failed by 0.05
  (`4.55 : 1` for the pink link over its tinted accent), so `readableGlow` scales a failing palette toward black by the
  smallest factor that passes (with a 0.5 % margin for 8-bit channel packing) and leaves passing palettes untouched.
- **The artwork mesh is at 0.42**, down from 1.0, so the glow reads like the reference while the song's colour still
  tints the page; the comparison image is `05b-glow/Glow-Night-vs-reference.png`.

### Step 6 - the sidebar's four notes

- **The playlist's "···" menu has Open and Play only.** The brief says it opens the playlist's existing menu; desktop has
  no playlist menu yet (the song menu is for songs), and Rename/Delete are collection-page actions (Step 15) whose dialogs
  are Step 21. I wired the two safe actions and left a note in the code; when Step 15/20 lands its playlist menu, replace
  this pop-up with it.
- **The Sort offers three of the phone's seven orders.** A sidebar row has a name and a owner/count line, no dates or
  artists, so Newest first, Oldest first, Artist, Album and Top voted would have to fall back to the manual order and
  pretend. Manual ordering, Title and Title (Z-A) are honest; the setting stores the key so the others can be added when
  the rows carry the data.
- **A signed-in account shows its initial, not its picture.** `AccountProfile.avatarUrl` exists but the sidebar does not
  load artwork (no loader is wired outside the pages); the brief allows the initial. If the owner wants the real picture,
  it is one `AsyncImage`-style call once Step 19/23 decides how account artwork is cached.
- **"Playing" tracks `PlayPlaylist` only.** A single track or a page collection clears `queueSourcePlaylistId`, so a queue
  started from a playlist and then extended by "Add to queue" keeps the pink row, but one started from a song row does
  not mark a playlist. The phone's "Playing from" (Step 9) will decide the final rule.

### Step 8 - the full player's notes

- **No `SharedTransitionLayout`: the artwork's flight is a shared rect.** The brief's morph puts the bar and the overlay in
  one `SharedTransitionLayout` with a shared `"player-artwork"` key. That layout would have to wrap the whole shell, which
  also holds the title bar's caption buttons and their native hit regions and the pop-up layer, so the caption buttons
  would sit inside the shared layout and the artwork could not be drawn above the gradient without also moving the
  gradient. Instead the bar publishes its artwork rect (`LocalPlayerBarArtwork`) and the overlay interpolates from it to
  the square with the same `GlassMotion.player` timing (`playerArtworkRect`), fading its own backdrop in and the bar's
  artwork out (`LocalPlayerCover`). The result is the same bounds animation, it is testable (`PlayerMorphTest`), and it
  avoids the flash the brief warns about because the bar's artwork is invisible while the overlay's copy is in flight.
- **A click on the sidebar cannot close the player, because the sidebar is not visible.** The overlay covers the whole
  workspace (the reference's full player does too), so the brief's "a click on the sidebar (if visible)" has no target;
  Escape, ⌄, Back and any menu action that navigates all close it.
- **Only the bar's artwork fades, not its whole content.** The brief asks for the bar's contents to fade with
  `exit(selectionMs)`; the overlay's backdrop covers the bar within the first frames, so only the artwork is faded (to keep
  the flight single). If the owner wants the title and controls to fade visibly, the backdrop's fade would have to be
  slower, which would show the page under the player for longer.
- **"Stats for nerds" opens today's Diagnostics page** (the only existing diagnostics surface) and closes the player;
  Step 21 restyles the sheet.
- **The ⌄ pill over a bright artwork reads slightly blue.** The `Pill` glass over the pink page picks up the lens's
  vibrancy and reads cooler than the like and … circles over the darker half; the role and tint are the catalogue's, so
  this is left as measured, not restyled by hand.

### Step 7 - the player bar's two notes

- **The seek lyric floats at the bar's centre, not at the cursor.** The brief asks for R3.17's line to be kept, and
  `PlayerTimeline` draws it centred above the seek bar (from the 88 dp dock). In the 76 dp bar it overlaps the white play
  circle while a drag is in progress (image `07-player-bar/Bar-Seek-Lyric`). I kept R3.17 unchanged as the brief says.
  The two honest fixes are to place the line over the cursor's x, or to raise the bar; both change a kept piece, so the
  choice is yours. Meanwhile the line still names the moment being dragged to and nothing else moves.
- **With the pill open, the wheel over the speaker does not move the volume; the pill itself does.** The pop-up layer
  takes the pointer, so the bar's own wheel handler only sees it while the pill is closed. That is what the brief
  describes ("the wheel over the pill (or, with the pill closed, the bar's speaker icon)"), so it is not a defect, only
  worth knowing: two notches over the pill cover the case a user would expect.
- **A pointer that never touches the pill leaves it open until a click.** The focusable pop-up takes every pointer event
  while it is open (the bar itself sees none), so the speaker's "exit" at the moment the pill appears cannot be told from
  the pointer actually leaving. The rule implemented is: the pill stays open while it is hovered and closes 250 ms after
  the pointer leaves it; any click outside or Escape closes it at once. Hovering the speaker and then moving straight off
  the bar leaves the pill open until the next click, which is the safe behaviour (no invented dismissal) but not exactly
  "closes 250 ms after leaving both". If the owner wants the stricter rule, the bar would have to stop the pop-up taking
  pointer input and track the pointer itself.

- **Scroll-under comes with the pages.** `LocalStageInsets` is provided by the stage and documented for the screens, but
  today's page content does not consume it yet, so the workspace starts below the bar (nothing hides under the buttons).
  Steps 11–18 move each page's first content inside its scroll container using the insets, which is when pages will
  scroll under the gradient and the bar as the vision asks.
- **Search moved with no replacement field yet.** The title bar's search box is gone; Ctrl+K still routes to the Search
  page and focuses its field via the shortcut registry, and the sidebar keeps its Search link until Step 6 removes it.
  Step 12 rebuilds Search's own field and suggestions; the suggestion logic is untouched.### Step 9 - where the old inspector went

- **Queue:** the full player's Queue panel (moved `QueueView`, unchanged, to `ui/player/QueuePanel.kt`): the playing
  song, Up next, the Autoplay section with Refresh, the time-left line, the undo notice and the drag reorder all keep
  their behaviour. The panel's � holds DJ order, Refresh suggestions and Reshuffle.
- **Lyrics:** the full player's Lyrics panel, the same `LyricsView` (`LyricsSurface.Player`).
- **Background:** no surface. "About this song" now says "About this song is in the player's � menu" in a notice; the
  player's menu row exists but has no sheet until Step 21. This is the one piece of the old inspector without a home in
  today's vision beyond the menu entry; if the owner wants the old background panel back as a sheet sooner, it is a
  small dialog around `SongBackgroundPanel`.
- **Toggling the queue:** the shortcut/command that used to open the queue column now opens the full player at Queue (the
  vision has no global queue panel); Lyrics does the same. The "Background" tab command shows the notice above.
- **Settings:** `inspectorWidthDp` stays in the settings file and the snapshot so old files load; it is marked unused.


## Owner, 19 November 2026: what guides the look, and the Home picture

**What counts, strongest first:** the owner's screenshots and ideas, then the phone app, then the mockups (a rough guide to wide-window layout only). The owner's Home picture is `references/home-owner-reference-2026-11-19.webp`; what it shows is written down in [references/README.md](references/README.md). Claude takes over the desktop UI from here; no other agent edits it.

Answers about the picture:

1. **Search: a field in the top bar.** A wide search field across the top of every page, as in the picture; suggestions drop under it and Enter opens the results page. Search leaves the sidebar. This replaces the separate Search tab of 17 November.
2. **Player bar: full width, as pictured.** Along the bottom edge on the same colour wash, not a floating pill. Left: previous, play, next and the time. Middle: artwork, title, "artist · album · year", like and the menu. Right: volume, repeat, shuffle and the arrow that opens the full player.
3. **Background: a setting.** The artwork wash (the whole window takes a blurred wash of the playing song's artwork) and the darker time-of-day glow are both kept; Settings → Look & feel gets a choice between them.
4. **Tile titles: below the artwork.** Already so in `ProviderTile` (title in white, grey second line); only its doc comment still says "inside", to correct. Change any tile that still prints its name inside the artwork.

### The full player's turntable (owner, 19 November)

The empty space above the full player's controls gets a spinning record. Approved picks (mockup: [references/turntable-mockup-2026-11-19.html](references/turntable-mockup-2026-11-19.html)):

1. **Tonearm as progress and seek.** The needle moves from the outer edge inward as the song plays; drag the arm and drop it anywhere on the record to jump there. Lifting it off the record pauses.
2. **Drag the record to scrub**, forwards or backwards (about 8 s per turn), with a **DJ scratch sound**: the song is heard at the dragged speed and direction while held.
3. **Flick sideways to skip:** the record slides out and the next (or previous) song's record slides in. The skip buttons use the same slide.
4. **The label plays and pauses.** On pause the record slows to a stop, and on play it spins back up; the sound slows and speeds up with it.
6. **Grooves show the song's sections** as rings (intro, verse, chorus, bridge, outro), from Riff+'s whole-song structure where it has one, otherwise from the analysis that exists; click a ring to jump there. Louder parts look denser.
7. **The song's artwork is the label**, with the title and artist printed round it.
8. **Spin speed follows the tempo** (the BPM Automix measures), so a slow song turns slower.
10. **Two decks during an Automix blend:** the next song's record comes in beside the first and they cross-fade.
11. **Double-click the label to like**, with a heart popping out of the record.
12. **Vinyl sound:** an optional soft crackle and warmth (a Look & feel or Sound setting, off by default).

Also decided:

- **When the queue or lyrics open, the record goes away too**; it comes back when they close.
- **Reduced motion:** the record does not spin; the tonearm, rings, label and buttons still work.
- **Not picked:** a 33 / 45 speed switch (5) and record sleeves for the queue (9).
- **New audio work:** the DJ scratch (2, 4) and vinyl sound (12) need new audio processing on the desktop engine. They are built only once the owner lifts the listening hold, and checked by ear by the owner. The rest is UI over existing commands.
- **It must look photo-realistic (owner, 19 November)**, not flat like the mockup. Drawn in code, so it stays sharp at any size and needs no photos or new libraries:
  - **Sheen that stays still while the record turns:** two soft light bands across the vinyl (a sweep gradient fixed to the window, not the record), so the grooves appear to turn under the light the way a real record does.
  - **Grooves:** many fine rings with slightly uneven brightness and a little noise, denser where the music is louder; a smooth run-out area before the label, and a raised lip at the edge.
  - **Label:** the artwork printed slightly matte, with a faint paper grain, the text curving round it, and a small spindle hole.
  - **Platter and arm:** a dark rubber mat edge under the record, a brushed-metal spindle, and a tonearm with a metal gradient, headshell and cartridge.
  - **Depth:** soft shadows of the record on the platter and of the arm on the record; the light from the top left, matching the glass.
  - **Optional dust:** a few faint specks that turn with the record, only when Vinyl sound is on.
  - Checked against close-up renders the owner approves before it ships.
- **The tonearm is straight (owner, 19 November)**, not S-shaped: a thin polished metal tube with a highlight along its top and a darker underside, a pivot with a bearing housing and screws, a knurled counterweight behind it, a tapered headshell with a finger lift, a black cartridge with a stylus, an arm rest and a cueing lever. Approved as "much better" than the first flat arm; the reference is the third turntable preview of 19 November.

- **Approved Option B follow-up:** Use a narrow cool reflection and a faint plum bounce over the groove texture. Draw the overhead graphite mount and its screw tab clear of the platter, with a recessed gimbal and a satin counterweight. The straight arm still tracks the full playable groove range. All deck controls use the existing player commands.

### Review answer, 19 November

- **Sidebar categories:** keep them as they are (Home, Podcasts, Radio, Library; owner: "dont change the categories, leave them as they are"). Search leaves the sidebar only because it moves to the top bar; no Explore item is added.
- **Library playlists:** tiles with covers, titles below, like Home (owner: "switch to tiles (B)"), replacing the Title / Songs / Total length table.
