# Phase 4 questions for the owner

## Morning report (17 November 2026, fourth run)

**Done and committed locally:** Phase 4 through Step 18; Steps 13, 15, 16, 17 and 18 are partly done. Steps 19-24 are
not started because the run reached its time limit. Nothing was pushed, published or opened as a PR.

### Steps

- **1-12, 14:** done (kits, shell, sidebar, player bar, full player, panels, mini/tray, Home, Search, Library).
- **13 Podcasts/Radio:** built on `CatalogPage` with LIVE badges. **Discover removal is blocked** on `BrowseProvider` /
  See all / collection tiles needing `CatalogBrowserStage` until the Step 15-16 routes can take them.
- **15 Playlist/Album pages and 16 Artist page:** colour pages, over-cover blocks, search/sort rows, track numbers,
  own-playlist menu, half-stage artist photo, buttons and shelves. **The shared `ImmersiveSplit` with Step 8, artist
  photos, Subscribe and Singles/Videos/fan shelves** are the open parts.
- **17 Downloads:** rebuilt with the phone's header, chips/Pending, search, statuses, progress, Ready tick and actions.
  Import and Blend keep their old layouts.
- **18 Encore:** new calm page with the five-period switch and arrows, Save CSV, big count-up number, summary/
  personality/facts, side-by-side top list and peak-hours bars (one bright peak), and lower Listening habits/Milestones/
  sources cards. **On this day/Forgotten favourites and Save as playlist** lack data/commands.

### Verification

- **Last commit:** `9c492a3` (plus this report's commit).
- **Lane:** PASS_LOCAL after Step 18: **1,430 tests / 283 suites**, zero failures, one deliberate skip, provider-jvm and
  source-drift PASS.
- **Nothing was pushed.**

### Gallery (twelve images that show the work)

- `phase4/05b-glow/Glow-Night-vs-reference.png`
- `phase4/07-player-bar/Bar-Dark-1440x900-1.0.png`
- `phase4/08-full-player/Player-Dark-1440x900-1.0.png`
- `phase4/09-player-panels/Panel-Queue-Dark-1440x900-1.0.png`
- `phase4/10-mini-tray/Mini-Compact-Dark-360x132-2.0.png`
- `phase4/11-home/Home-Dark-1440x900-1.0.png`
- `phase4/12-search/Search-Results-1440x1200-1.0.png`
- `phase4/13-catalog/Podcasts-Dark-1440x1400-1.0.png`
- `phase4/14-library/Library-All-Dark-1440x950-1.0.png`
- `phase4/15-collections/Playlist-Bright-1440x900-1.0.png`
- `phase4/16-artist/Artist-White-1440x900-1.0.png`
- `phase4/17-downloads/Downloads-Dark-1440x900-1.0.png`
- `phase4/18-encore/Encore-Top-Dark-1440x1000-1.0.png`

### Owner screen checks, in order

1. Home: chips, the one large speed-dial row, a mood photo, names inside tiles and the hover play circle.
2. Sidebar search: the drop-down, arrows/Enter, Esc twice; the results page's top card and shelves.
3. Podcasts and Radio: chips, LIVE badges, end links.
4. Library: chips, shortcut cards, sort headers, scrolled glass header, every tab.
5. Playlist/album/artist pages: colour split, over-cover block, search/sort, track numbers, stacked layout, artist page.
6. Downloads: header, Pending, four statuses and actions.
7. Encore: period switch and arrows, the counting number, the top list/peak charts, then the lower cards.

#

### Step 19 - Account and the section bento are still the old ones

Settings' opening page is rebuilt. The Account page still shows today's single profile Card and sign-out confirmation
rather than the phone's saved-accounts rows and the two-card signed-out layout; the section pages open the existing
`SettingsCard` stack rather than the phone's bento of mixed-size tiles, and the M4/M5 page-growth transitions are not
rebuilt. Every setting remains reachable. Say if the Account saved-accounts work and the bento should follow.


### Step 20 - the song menu sub-menu and complete tooltip coverage

The tooltip bubble and the shortcut panel are rebuilt. The song menu was not re-cut into the phone's four groups with a
live "Add to playlist" sub-menu; it stays on the existing glass context menu, and only the tooltips already present are
styled. Say if the grouped song menu and the missing icon-button tooltips should be the next pass.


### Steps 21-22 - dialogs/sheets and the remaining state wiring

Step 21 was not re-cut in this run: the dialogs, sheets, Sing pop-up, selection bar and notices keep their earlier glass
implementations. Step 22's kit and Home/Library skeletons are in place; the other pages' skeletons and empty-state
wiring, and the state gallery, are not. Say if these two should be the next pass before the release audit.
## Open questions, most important first (detailed below)

1. **Steps 19-24 are not started** (Account/Settings, menus/tooltips, dialogs/sheets, shared states, audit, retire/G2).
2. **`ImmersiveSplit` is not shared with the full player** (Step 15).
3. **Discover cannot be removed yet** (Step 13).
4. **Import and Blend still use their old layouts** (Step 17).
5. **Artist Subscribe/photo/Singles-Videos-fans are missing** (Step 16).
6. **Encore's On this day/Forgotten favourites and Save as playlist** (Step 18).
7. **Library has no Encore week time, Podcasts or History data** (Step 14).
8. **Search provider filters/top result and the narrow rail panel** (Step 12).
9. **Podcast category chips share one feed** (Step 13).
10. **The G1 tray/mini-player questions remain open.**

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
