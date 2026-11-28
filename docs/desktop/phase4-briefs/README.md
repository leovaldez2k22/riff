# Phase 4 task briefs: the design vision, in Kyant glass, with the phone's motion (recovery R4)

Written 16 November 2026 against `desktop/foundation` at `161f3b6`. Phase 4 builds the desktop app the owner designed on 15–16 November, part by part, in [the design vision](../design-vision-2026-11-16.md). It replaces Phase 3 Steps 20–23 (R3.23–R3.26), which were written for the old layout. Phase 3 Steps 1–19 are done, including the Kyant spike (R3.22), so Kyant Backdrop 2.0.1 is already pinned and `$D/ui/glass/KyantGlass.kt` exists.

The phase has three threads:

- **The design:** every one of the 35 parts in the design vision.
- **Glass:** every surface that should be glass is drawn by Kyant, in one family of roles. This page's [glass catalogue](#the-glass-catalogue) lists every surface.
- **Motion:** everything that appears, leaves, moves or changes does so calmly, with the phone's timings. This page's [motion catalogue](#the-motion-catalogue) lists every moment.

Each brief is handed to a model on its own, together with this page. They're written for a model that hasn't seen this project before, and they're deliberately explicit about UI: exact sizes, exact timings, exact phone files, and what each gallery image must show.

**Read this page first, every time.** The two catalogues below are part of every brief. A brief says "glass role `Card`" or "motion M-12" and expects you to look them up here.

## Order

| Step | Task | Brief | Waits for | Difficulty |
|---|---|---|---|---|
| **A. Foundations** |||||
| 1 | R4.1 | [Motion kit: pace, press, hover, rise-in, transitions](01-R4.1-motion-kit.md) | — | Medium |
| 2 | R4.2 | [Kyant glass kit: roles, tokens, faces above glass](02-R4.2-glass-kit.md) | — | Hard |
| 3 | R4.3 | [Glass pop-up host: capture, unfold, veil](03-R4.3-popup-host.md) | Steps 1–2 | Hard |
| 4 | R4.4 | [Liquid controls: switch, slider, segmented, chips, tab lens](04-R4.4-liquid-controls.md) | Steps 1–2 | Hard |
| **B. The frame** |||||
| 5 | R4.5 | [Shell scene, title-bar gradient and page transitions](05-R4.5-shell-and-transitions.md) | Steps 1–2 | Hard |
| 5b | R4.5b | [The living background glow (owner, 16 November)](05b-R4.5b-living-glow.md) | Step 5 | Medium |
| 6 | R4.6 | [Sidebar](06-R4.6-sidebar.md) | Steps 4–5 | Medium |
| 7 | R4.7 | [Player bar and the volume pill](07-R4.7-player-bar.md) | Steps 3–5 | Hard |
| 8 | R4.8 | [Full player: layout, open and close, visualizer](08-R4.8-full-player.md) | Step 7 | Hard |
| 9 | R4.9 | [Queue, lyrics and DJ order inside the full player; the queue column goes](09-R4.9-player-panels.md) | Step 8 | Hard |
| 10 | R4.10 | [Mini-player and tray](10-R4.10-mini-and-tray.md) | Step 8 | Medium |
| **Owner gate G1:** the frame's gallery images. **Deferred (owner, 16 November):** write the G1 entry after Step 10 and carry straight on; the owner reviews the frame and its fixes later. |||||
| **C. Pages** |||||
| 11 | R4.11 | [Home](11-R4.11-home.md) | Step 10 | Medium |
| 12 | R4.12 | [Search: the drop-down and the results page](12-R4.12-search.md) | Step 10 | Medium |
| 13 | R4.13 | [Podcasts and Radio; Discover goes](13-R4.13-podcasts-radio.md) | Step 11 | Easy |
| 14 | R4.14 | [Library: shortcut row and tables](14-R4.14-library.md) | Step 10 | Medium |
| 15 | R4.15 | [Playlist and album pages](15-R4.15-collections.md) | Step 10 | Hard |
| 16 | R4.16 | [Artist page](16-R4.16-artist.md) | Step 15 | Medium |
| 17 | R4.17 | [Downloads, Import and Blend](17-R4.17-downloads-import-blend.md) | Step 14 | Medium |
| 18 | R4.18 | [Encore](18-R4.18-encore.md) | Step 10 | Medium |
| 19 | R4.19 | [Account, Settings and Diagnostics](19-R4.19-account-settings.md) | Step 10 | Hard |
| **D. Pop-ups** |||||
| 20 | R4.20 | [Menus, tooltips and the shortcut panel](20-R4.20-menus-tooltips.md) | Step 3 | Medium |
| 21 | R4.21 | [Dialogs, sheets, Sing, selection bar and notices](21-R4.21-dialogs-sheets.md) | Step 20 | Hard |
| **E. Finish** |||||
| 22 | R4.22 | [Shared states: loading, empty, offline, failed](22-R4.22-shared-states.md) | Steps 11–19 | Easy |
| 23 | R4.23 | [Glass and motion audit, reduced motion, frame time](23-R4.23-audit.md) | Steps 1–22 | Hard |
| 24 | R4.24 | [Retire the old glass, tune, final lane](24-R4.24-retire-and-tune.md) | Step 23 | Hard |
| **Owner gate G2:** the whole gallery and the Owner screen checks. Stop after Step 24. |||||

**Difficulty** says how carefully to work. **Hard** steps touch rendering or shared state in ways a test can't fully check. Follow those briefs literally. At their "Stop and ask" points, record the question and take the safest choice (see below) rather than improvising.

**Steps that can run in either order** (for example 12 and 14) are listed in the order to do them anyway. Don't reorder.

## How to work through the steps

Your job is to finish every step in this list, one after another, without waiting to be told to continue.

- **After a step's commit, go straight on to the next step.** Don't stop to summarise or ask whether to continue. Write the step's section in `docs/desktop/phase4-status.md` (rule 9) and move on.
- **Stop only at owner gate G2, after Step 24, or at the end of the list.** Nothing else ends the run (owner, 16 November).
- **"Stop and ask" now means "ask and carry on".** Every "Stop and ask" section, in this page, the Phase 3 README or a brief, and every "stop and ask" inside a brief, works like this:
  - Write the question in `docs/desktop/phase4-questions-for-owner.md`: the step, what you found, the options, and what you did meanwhile.
  - Take the safest choice the brief allows (usually the phone's behaviour, or leaving the part out; never invented data), mark it `// OWNER-QUESTION: <short text>`, and finish the rest of the step.
  - If the question blocks the whole step, mark the step "Blocked" in `phase4-status.md`, commit what's safe, and go on to the next step that doesn't depend on it.
- **A long step is not a reason to stop.** Commit each finished part and continue.
- **Never mark a step done** if its tests or the desktop lane didn't pass. If a real failure resists about an hour, restore your own uncommitted changes for that step, record the output and the step as "Blocked", and go on to the next step that doesn't depend on it. Never weaken or delete a test to make it pass.
- **At the end (G2 or the end of the list),** say which steps are done and blocked, what is committed, and every open question. List the gallery folders the owner should open, and say what each image shows.

## Where to work, building and testing

**Everything in the Phase 3 README applies unchanged:**

- "Where to work", with the shorthand `$D`, `$T`, `$DD`, `$DT`, `$K`, `$KT`, `$KR`
- "Building and testing", including the PowerShell variables, the commands, `--offline` and the known flaky tests
- "Rules every brief inherits", rules 1–11
- "Stop and ask, in every step"
- "Where product rules come from"

Read them in [../phase3-briefs/README.md](../phase3-briefs/README.md). The changes for Phase 4:

- **The status file** is `docs/desktop/phase4-status.md`, not `phase3-status.md`.
- **Audit rows** are R4.1 to R4.24 in the "Phase 4" section of [the recovery audit](../recovery-audit-2026-11-11.md).
- **Gallery folders** are `artifacts/desktop/gallery/phase4/<step-number>-<short-name>`, for example `phase4/07-player-bar`.
- **Rule 4 (no new libraries) is strict.** Kyant Backdrop and Shapes are already pinned. Compose's own animation APIs (`AnimatedContent`, `AnimatedVisibility`, `SharedTransitionLayout`, `animateContentSize`, `Modifier.animateItem`, `Animatable`) are all in Compose 1.12.2, which is already a dependency. Nothing else is needed. If you think something is, stop and ask.
- **Rule 6 (the phone's code wins)** extends to the design vision: where the vision and the phone's code disagree, **the vision wins**, because the owner approved it later. Where the vision is silent, the phone's code wins. Where both are silent, this page and the brief decide.

## Rules for this phase

These add to Phase 3's rules 1–11.

12. **One glass family.** Every glass surface goes through `RiffGlassSurface` / `Modifier.riffGlass(role)` from Step 2. **Never** call Kyant's `drawBackdrop` directly outside `$D/ui/glass/`. **Never** draw a translucent rectangle and call it glass. The lint from Step 2 checks both.
13. **One motion family.** Every animation takes its timing from `GlassMotion` and the `RiffMotion` helpers of Step 1, and reads `LocalMotionPolicy`.
    - **Never** write `tween(300)`, a bare `spring()` or `animate*AsState(x)` without a spec.
    - A literal duration is allowed only where something follows a finger or the music. Mark it `// motion: gesture` or `// motion: music-timed`, as the phone does.
    - The motion lint from Step 1 checks this.
14. **Reduced motion is never an afterthought.** Every moment in the motion catalogue has a reduced-motion column. Implement it in the same change as the motion, and test it.
15. **Calm, not busy.** The owner's word for the phone's motion is calm.
    - Nothing bounces, except the two places the phone uses `pop` (a settings icon turning on, a selection tick).
    - Nothing loops, except the visualizer and the loading shimmer.
    - Nothing moves further than it needs to: page slides are 1/12 of the width, rises are 4–16 dp.
    - What leaves is a quarter quicker than what arrives (`GlassMotion.exit`).
    - If a moment isn't in the catalogue and you are tempted to animate it, don't. Write it in your step notes as a suggestion.
16. **Text is never glass and never bent.** Text, icons and artwork sit **above** the glass, drawn after it, never inside the backdrop a lens bends. This is the phone's chip rule (ae82ee2): a face drawn inside the source would be refracted by its own lens.
17. **Gallery images prove each part.** Every step names images. Each image is checked by opening it, and the step notes say what you saw. A brief's "must show" list is a checklist: tick each item in the notes.
18. **Animations are checked headlessly.** You can't watch the window (rule 1). Instead:
    - render a moment's frames in the gallery at fixed clock times with `ImageComposeScene` and a manual `MainClock`, for example 0 %, 25 %, 50 % and 100 % of the duration, as a strip of four images side by side (`renderMotionStrip`, from Step 1)
    - test the specs themselves in unit tests (durations, easings, reduced motion)

## The glass catalogue

**What Kyant does.** Kyant draws a piece of glass by reading a recorded layer of what lies behind it (a `LayerBackdrop`) and drawing it again through effects:

- `vibrancy()` lifts saturation
- `blur(r)` frosts it
- `lens(height, amount, chromaticAberration)` bends the edge like real glass, with the colour fringe
- `Highlight.Default` adds the specular rim

**The desktop's layer.** The shell's artwork backdrop (`ShellBackdrop`) is recorded once, into `RiffBackdrop.kyant`, and only while some glass reads it. Pages draw on top of it.

**Roles.** Step 2 builds the family below. Values are starting points taken from the phone. Step 24 tunes them against gallery images, never by eye on a window.

| Role | Used for | Lens | Blur | Tint over the glass | Rim | Corner | Phone reference |
|---|---|---|---|---|---|---|---|
| `Chrome` | sidebar panel, player-bar pill, full player's slim strip, selection bar | user's glass strength (`kyantGlassLook`) | user's frost | none on Full; Frost adds the user's frost veil | hairline, white 10 % | sidebar `RiffRadius.card`; pills full | `RiffKyantGlass.kt`, 546767c, 0cee646 |
| `Card` | Library shortcut cards, Encore cards, Settings tiles, Account cards, Import and Blend panels, empty-state card | user's glass strength, × 0.6 | user's frost + 2 dp | the section's colour at 8 % where the vision gives one (Settings) | hairline | `RiffRadius.card` | 4e7926e (page cards) |
| `Pill` | buttons that are glass: Shuffle, Save, Subscribe, Radio, ⋮ circles, the paging arrows, play-on-hover circles, like and … in the full player | `RiffLiquidTabs.lensHeight` / `lensAmount` | 8 dp | none | hairline | full | `GlassCategoryChip.kt` |
| `Chip` | category and filter chips, Library and Downloads chips, the Type pill in tables | as `Pill` | 8 dp | **selected:** white 92 %, with text in the page's colour | hairline | full | ae82ee2: **the face is drawn above the glass** |
| `Field` | the sidebar search box, "Search this playlist", "Search downloaded songs", Settings search | none (flat) | user's frost + 4 dp | black 18 % (reads as inset) | hairline, white 8 % | full | `RiffInputs.kt` today |
| `Popup` | menus, sub-menus, dialogs, sheets, the search drop-down, notices, tooltips, the shortcut panel, Sing, the volume pill | `RiffGlassPopup`: bend on, colour fringe always on | `RiffMenu.blur` (22 dp) × the user's frost / 10 % | `RiffMenu.tint` at `RiffMenu.tintAlpha` (neutral grey) | `RiffMenu.rim`, `RiffMenu.rimWidth` | `RiffMenu.corner` (28 dp); tooltips 10 dp | `RiffKyantPopup.kt`, `FrostedPopup.kt`, b24a872 |
| `Control` | the liquid switch thumb, slider thumbs (seek-bar thumb excluded), the segmented pill, the sidebar's selection lens | `RiffLiquidSwitch`, `RiffLiquidSlider`, `RiffLiquidTabs` | from those objects | none | from those objects | from those objects | `RiffLiquidToggle.kt`, `RiffLiquidSlider.kt`, `RiffKyantTabs.kt`, `KyantTabMotion.kt` |

**Every quality setting has a defined look** (`GlassQuality` from the user's setting):

- **Full:** the table above.
- **Frost:** the same, but `lens(...)` is left out. Blur and tint stay. This is already how `kyantGlass` behaves.
- **Solid:** no Kyant at all. The surface is `RiffColors.raised` (or the role's solid colour) with the same rim and corner. `kyantReaders` must not rise. Text contrast must pass `PaletteParityTest`.
- **Software canvas:** no highlight. The phone turns the highlight off on a software canvas (4e7926e); Step 2 ports the probe.

**What is never glass:**

- **The title bar:** an always-black gradient (vision 1.2).
- **Artwork and photos.**
- **Text.**
- **Table rows** (a row's hover is a flat wash, for frame time).
- **The seek bar's track** (its own drawing, R3.17).
- **Lyrics.**

**The surfaces, one by one.** This is the checklist Step 23 audits. "—" means no glass, on purpose.

| # | Surface | Role | Step |
|---|---|---|---|
| G1 | Sidebar panel (full and narrow) | `Chrome` | 6 |
| G2 | Sidebar search box | `Field` | 6 |
| G3 | Sidebar selected-item lens | `Control` (tab lens) | 6 |
| G4 | Sidebar playlist row hover | — (flat wash) | 6 |
| G5 | Title bar | — (black gradient) | 5 |
| G6 | Back / Forward buttons | — (icons over the gradient) | 5 |
| G7 | Player-bar pill | `Chrome` | 7 |
| G8 | Volume pill above the bar | `Popup` (with a `Control` slider thumb) | 7 |
| G9 | Player-bar like / lyrics / repeat / shuffle / Sing icons | — (icons on the pill) | 7 |
| G10 | Full player: like and … circles | `Pill` | 8 |
| G11 | Full player: output row (This PC, Cast, lyrics, queue, mini-player) | `Pill` | 8 |
| G12 | Full player: volume slider thumb | `Control` | 8 |
| G13 | Full player: the queue and lyrics slim strip | `Chrome` | 9 |
| G14 | Queue row hover, drag shadow | — (flat wash), the dragged row lifts as a `Card` | 9 |
| G15 | DJ order: Build up / Steady / Wind down | `Control` (segmented) | 9 |
| G16 | Mini-player: buttons and the pin | `Pill`, reading the mini window's own backdrop | 10 |
| G17 | Tray menu | `Popup`, frosted over the song's artwork (Step 10) | 10 |
| G18 | Home chips | `Chip` | 11 |
| G19 | Speed-dial and shelf paging arrows | `Pill` | 11 |
| G20 | Tile play-on-hover circle | `Pill` | 11 |
| G21 | Search drop-down | `Popup` | 12 |
| G22 | Search results: filter chips | `Chip` | 12 |
| G23 | Search results: top-result card | `Card` | 12 |
| G24 | Podcasts and Radio chips | `Chip` | 13 |
| G25 | Radio LIVE badge | — (solid pink, as on the phone) | 13 |
| G26 | Library chips | `Chip` | 14 |
| G27 | Library shortcut cards (Downloads, On this PC, Encore) | `Card` | 14 |
| G28 | Table header row (sticky) | `Chrome`, thin, Frost only | 14 |
| G29 | Table Type pill | `Chip` (small, not selectable) | 14 |
| G30 | Collection page: Shuffle, Save, Download, ⋮ | `Pill` | 15 |
| G31 | Collection page: Play | — (white solid pill, as on the phone) | 15 |
| G32 | Collection page: search field and Sort | `Field`, `Pill` | 15 |
| G33 | Artist page: Play, Shuffle, Subscribe, Radio | Play white solid; the rest `Pill` | 16 |
| G34 | Downloads chips and search | `Chip`, `Field` | 17 |
| G35 | Import drop zone and the review panel | `Card` (the drop zone with a dashed rim) | 17 |
| G36 | Blend panels | `Card` | 17 |
| G37 | Encore period switch | `Control` (segmented) | 18 |
| G38 | Encore top-list switch | `Control` (segmented) | 18 |
| G39 | Encore cards (number block, list, chart, sections) | `Card` | 18 |
| G40 | Account cards | `Card` | 19 |
| G41 | Settings: search field | `Field` | 19 |
| G42 | Settings: account row, Moods row, section tiles, bento tiles | `Card` with the section tint | 19 |
| G43 | Settings: switches, sliders, segmented | `Control` | 19 |
| G44 | Song menu, sub-menu, every context menu | `Popup` | 20 |
| G45 | Tooltips | `Popup` (small corner, no lens) | 20 |
| G46 | Shortcut panel | `Popup` over a veil | 20 |
| G47 | Dialogs | `Popup` over a veil | 21 |
| G48 | Sheets: sleep timer, speed, Cast, M4A | `Popup` | 21 |
| G49 | Sing pop-up | `Popup` | 21 |
| G50 | Selection bar | `Chrome` | 21 |
| G51 | Notices | `Popup` (pill) | 21 |
| G52 | Empty, offline and failed cards | `Card` | 22 |
| G53 | Loading placeholders | — (flat shapes with a shimmer) | 22 |

## The motion catalogue

**What the specs mean.** Every spec below is written with `GlassMotion` (`$D/Motion.kt`, the phone's values) and Step 1's helpers:

- **Durations** are in ms before the user's pace: `pressMs` 130, `selectionMs` 260, `screenMs` 420, `sheetMs` 450, `playerMs` 520, `playerOpenMs` 700, `playerCloseMs` 600, `artworkMs` 520, `ambientMs` 1200.
- **`timed(ms)`** is a tween with the calm easing (0.2, 0, 0, 1). **`exit(ms)`** is the same at 3/4 of the duration. **`player(open)`** uses the player easing (0.32, 0, 0.12, 1).
- **`settle`** is a spring, damping 0.9, stiffness MediumLow. **`pop`** is damping 0.42, stiffness Medium: only where marked. **`playerSettle`** is damping 1, stiffness Low.
- **`stagger(i)`** is `min(i × 35, 280)` ms × the pace.
- **`ramp(p, a, b)`** is `motionRamp`, the phone's smoothstep.

**Pace and reduced motion.** The pace (Calm 1.0, Quick 0.7) multiplies every duration; Step 1 wires it to a setting. "Reduced" means `LocalMotionPolicy.current.reduced`: every `timed`, `exit`, `settle`, `pop` and `player` spec already becomes `snap()` there.

### Navigation

| # | Moment | Enter | Exit | Reduced | Phone source | Step |
|---|---|---|---|---|---|---|
| M1 | Sidebar destination changes (Home → Library, any root) | fade, `timed(screenMs)` | fade, `exit(screenMs)` | none (instant) | `ShellScene.kt` ~line 80, direction 0 | 5 |
| M2 | Going deeper (open a playlist, album, artist, search results, a Library table row) | fade + slide in from the end by width/12, `timed(screenMs)` | fade + slide out to the start by width/12, `exit(screenMs)` | none | `ShellScene.kt`, direction 1 | 5 |
| M3 | Going back (Back button, Alt+←, mouse back) | as M2, mirrored | as M2, mirrored | none | direction −1 | 5 |
| M4 | Settings: opening a section, or a page within one | fade + scale from 0.9 + rise by height/24, `timed(screenMs)` | fade + scale to 1.05, `exit(screenMs)` | none | `ShellScene.kt` lines 70–77 | 19 |
| M5 | Settings: back out of a section | fade + scale from 1.05 + slide by −height/40 | fade + scale to 0.92 | none | same | 19 |
| M6 | A tab within a page (Library chips, Search filters, Podcasts and Radio chips, Encore period) | the content cross-fades, `timed(selectionMs)` / `exit(selectionMs)`; the chip's selection slides (M30) | — | instant | `GlassSegmented.kt` | 11–18 |
| M7 | The scroll position on returning to a page | restored, no animation | — | — | `NavigationStateHolder` today | 5 |

### The frame

| # | Moment | Spec | Reduced | Step |
|---|---|---|---|---|
| M8 | The shell's artwork backdrop changes song | cross-fade, `timed(artworkMs)` (exists in `ShellBackdrop`) | instant | 5 |
| M9 | Colour pages' artwork colour changes | `animateColorAsState`, `timed(artworkMs)` (phone `ArtworkColor.kt:60`) | instant | 8, 15, 16 |
| M10 | Home's mood photo appears, changes or goes | cross-fade, `timed(ambientMs)` (phone `AmbientTheme.kt:105`) | instant | 11 |
| M11 | The sidebar narrows or widens (window under 900 px, or a drag) | width `animateDpAsState`, `timed(selectionMs)`; labels fade out first (`ramp(p, 0, .4)` of the narrowing), fade in last (`ramp(p, .6, 1)`) | instant | 6 |
| M12 | The sidebar's selection moves | the lens glides to the new row with `settle`, and stretches 8 % along its path (phone `KyantTabMotion.kt`) | instant | 6 |
| M13 | Hovering any row, tile, button or chip | a white wash 0 → 6 %, `timed(pressMs)`, leaving `exit(pressMs)` | instant | 1 |
| M14 | Pressing anything clickable | scale 0.985, `timed(pressMs)` (phone `motionClickable`) | none | 1 |
| M15 | Back / Forward becoming available | alpha 0.38 ↔ 1, `timed(selectionMs)` | instant | 5 |
| M16 | The player bar's song changes | artwork cross-fades `timed(artworkMs)`; title and artist leave upwards (fade + slide by −height/6, `exit(selectionMs)`) and the new ones rise in (fade + slide by height/6, `timed(selectionMs)`) | cross-fade only | 7 |
| M17 | Play ↔ pause ↔ Retry | icon cross-fade + scale from 0.85, `timed(selectionMs)` | instant | 7 |
| M18 | Repeat, shuffle, Sing, like turning on or off | colour `animateColorAsState`, `timed(selectionMs)`; the like icon scales 1 → 1.15 → 1 with `pop` | colour only | 7 |
| M19 | The status line under the title (loading, failed) | cross-fade, `timed(selectionMs)` | instant | 7 |
| M20 | Seek bar on hover or drag | the track thickens 4 → 6 dp, `timed(pressMs)`; the lyric bubble fades and rises 4 dp, `timed(selectionMs)` | thickness only | 7 |
| M21 | The volume pill opening | unfolds upwards from the speaker icon (M40's `UnfoldShape`, anchored at the pill's bottom centre), `settle`; contents `ramp(p, .18, .85)` and rise 4 dp | appears at once | 7 |
| M22 | The volume pill closing | folds back, `exit(selectionMs)`, starting 250 ms after the pointer leaves both the icon and the pill (the gap counts) | goes at once, same delay | 7 |

### The player

| # | Moment | Spec | Reduced | Step |
|---|---|---|---|---|
| M23 | Opening the full player | a `SharedTransitionLayout` bounds transform carries the bar's artwork to the left 9-part square, `player(open = true)` (700 ms, player easing). The colour fills in behind it, `timed(playerOpenMs)`. The right column's rows rise in with `stagger(i)`, each `timed(screenMs)` and rising 12 dp. The bar's own contents fade out, `exit(selectionMs)` | cross-fade, `timed(selectionMs)` with the pace | 8 |
| M24 | Closing it (⌄, Esc, or a sidebar click) | the reverse with `player(open = false)` (600 ms); the right column fades out first, `exit(selectionMs)` | cross-fade | 8 |
| M25 | Controls ↔ queue, lyrics or DJ order | the controls fade out and drop 12 dp, `exit(screenMs)`; the panel fades in and rises from 24 dp, `timed(screenMs)`; the slim strip rises from below the window edge, `timed(sheetMs)`, after a `stagger(2)` delay. ✕ reverses it. Queue ↔ lyrics directly: cross-fade only | cross-fade only | 9 |
| M26 | The current lyric line changes | the active line's scale (1 → 1.04) and alpha (0.45 → 1) move with `timed(selectionMs)`; the list scrolls with `timed(artworkMs)` (exists in `LyricsPanel`) | instant, no scroll animation | 9 |
| M27 | Queue rows reorder, appear or leave | `Modifier.animateItem(placementSpec = settle, fadeIn = timed(selectionMs), fadeOut = exit(selectionMs))`; the dragged row lifts as a `Card`, scaling to 1.02 with `settle` | instant | 9 |
| M28 | The visualizer | 24 bars, at most 30 updates a second, eased toward each new value (`// motion: music-timed`); they settle to rest over `artworkMs` when paused | one still picture | 8 |
| M29 | Mini-player compact ↔ expanded | the window resizes at once (never animate a native window's size); its contents cross-fade, `timed(screenMs)` | instant | 10 |

### Controls

| # | Moment | Spec | Reduced | Step |
|---|---|---|---|---|
| M30 | Chips, segmented controls: selection moves | the liquid pill glides with `settle`, magnifying 1.2× mid-move (`RiffLiquidTabs.MAGNIFY`); the old face's colour fades `exit(selectionMs)` and the new one's `timed(selectionMs)` | instant | 4 |
| M31 | The liquid switch | the thumb travels with `settle`, swelling while held (phone `RiffLiquidToggle.kt`); the track colour `timed(selectionMs)`. A Settings tile's icon pops with `pop` | instant | 4 |
| M32 | The liquid slider | the thumb follows the pointer (`// motion: gesture`) and grows ×1.5 while held, `settle` (`RiffLiquidSlider.PRESSED_SCALE`) | no growth | 4 |
| M33 | A tick in selection mode | fill with `pop` (phone `SongSelection.kt:206`) | `timed(selectionMs)` | 21 |
| M34 | Focus ring (keyboard) | fades in, `timed(pressMs)` | instant | 1 |

### Pages

| # | Moment | Spec | Reduced | Step |
|---|---|---|---|---|
| M35 | A page's sections arriving the first time it opens (Home shelves, Library shortcut cards, Encore sections, Account cards, a collection's header buttons) | rise-in: alpha 0 → 1, rising 16 dp (`RiffSettings.enterRise` on the phone), scale 0.96 → 1, `timed(screenMs)` after `stagger(i)`. **Once per page visit** (`rememberSaveable`), not again on scroll back (phone `bentoEnter`) | already there | 1, then 11–19 |
| M36 | Settings tiles arriving | M35 exactly (phone `SettingsBento.kt:64`) | already there | 19 |
| M37 | Settings' Moods row expanding in place | `animateContentSize(settle)`; the chips appear with `scaleIn(pop) + fadeIn` (phone `SettingsMoods.kt:94`); the tiles below move down with the size change | instant | 19 |
| M38 | Artwork loading anywhere (tiles, covers, photos) | fade in, `timed(artworkMs)`; a placeholder is shown underneath, never a blank | instant | 11 |
| M39 | Encore's big number and charts | the number counts up from 0, and bars and calendar cells grow from 0, over `timed(ambientMs)` (phone `EncoreScreen.kt:279`, `EncoreCharts.kt:65`); once per visit | final values at once | 18 |
| M40 | Speed-dial and shelf paging | scroll by one page with `timed(artworkMs)`; the active dot widens 6 → 16 dp, `timed(selectionMs)` | instant | 11 |
| M41 | Tile hover | the play circle fades in and scales from 0.9, `timed(selectionMs)`; the artwork darkens 0 → 12 %, `timed(pressMs)`. **No lift and no zoom** | circle appears at once | 11 |
| M42 | Download progress, status changes | progress `animateFloatAsState`, `timed(selectionMs)`; status text cross-fades; the green tick appears with `pop` | instant | 17 |
| M43 | Import's three steps | as M2 between steps (forward slides from the end, back from the start) | none | 17 |
| M44 | A table's sort or filter changes | the rows cross-fade, `timed(selectionMs)`; the sort arrow rotates 180°, `timed(selectionMs)` | instant | 14 |
| M45 | The artist photo arriving | fade, `timed(artworkMs)`, and scale 1.03 → 1, `timed(ambientMs)` | fade only | 16 |

### Pop-ups

| # | Moment | Spec | Reduced | Step |
|---|---|---|---|---|
| M46 | A menu opening | `UnfoldShape`: grows from a 40 dp rounded footprint at the anchor to full size, `settle`; shadow grows with it; the contents `ramp(p, .18, .85)` and rise 4 dp (phone `PlayerActionMenu.kt` lines 39–118, copy it) | appears at once | 3, 20 |
| M47 | A menu closing | the same, backwards, `exit(selectionMs)` | at once | 3, 20 |
| M48 | A sub-menu (Add to playlist ›) | M46, anchored at the parent row's end edge; the parent stays open | at once | 20 |
| M49 | A dialog | veil 0 → 50 % black, `timed(screenMs)`; the card fades and scales from 0.94, `settle`; closing `exit(selectionMs)` for both | veil only, at once | 3, 21 |
| M50 | A sheet (sleep timer, speed, Cast, M4A) | from a menu row: the menu closes (M47) and the sheet unfolds from the same anchor (M46) with `timed(sheetMs)`; from a button: M46 anchored at the button | at once | 21 |
| M51 | The Sing pop-up | M46 from the Sing button; between its three states the size changes with `animateContentSize(settle)` and the contents cross-fade, `timed(selectionMs)` | at once | 21 |
| M52 | The search drop-down | M46 anchored at the search box's bottom edge; rows rise in with `stagger(i)`, up to 8 rows; the keyboard highlight glides between rows with `settle` | at once | 12 |
| M53 | The selection bar | rises from behind the player bar: slide by its own height + fade, `timed(sheetMs)`; leaving `exit(sheetMs)`; the count changes with a vertical roll (old up, new in from below, `timed(selectionMs)`) | at once | 21 |
| M54 | A notice | fade + slide up by height/6, `timed(selectionMs)`; leaves `exit(selectionMs)` after 4 s (6 s with Undo); a newer notice cross-fades over the old (phone notice motion) | at once | 21 |
| M55 | A tooltip | after a 500 ms hover delay, fade in `timed(pressMs)`; leaves at once on pointer exit (`exit(pressMs)`) | at once | 20 |
| M56 | The shortcut panel (?) | M49 | M49 | 20 |
| M57 | The tray menu | fade + scale from 0.96, `timed(selectionMs)` (it is its own window, so `UnfoldShape` from an anchor isn't available) | at once | 10 |

### Loading

| # | Moment | Spec | Reduced | Step |
|---|---|---|---|---|
| M58 | Placeholder shapes | a soft shimmer sweeping left to right every 1600 ms (`// motion: loop`, the only loop besides the visualizer) | static shapes | 22 |
| M59 | Placeholder → content | content cross-fades over the placeholder, `timed(screenMs)` | instant | 22 |

## The gallery for this phase

- **Add images** in a new file `$T/ui/PhaseFourGallery.kt`, called from `OffscreenGallery.kt` the way `PhaseSixGallery.kt` and `PhaseEightGallery.kt` are.
- **Three backdrops for every glass image:** the Bright, Dark and White cover colours the `Cover-*` images use (`OffscreenGallery.kt` ~99–103). The White cover is the hard case for contrast.
- **Three qualities where a step says so:** Full, Frost and Solid.
- **Window sizes:** 1440×900 for full-window images, 960×720 for the narrow-sidebar images, and the mini-player's own sizes for Step 10.
- **Motion strips** (`renderMotionStrip`, Step 1): four frames side by side at 0, 25, 50 and 100 % of the moment's duration, named `<moment>-strip.png`, for example `M23-open-strip.png`.
- **Every step's notes** list each image with one line on what it shows, and tick its "must show" items.

## Owner gates

- **G1, after Step 10 (deferred by the owner on 16 November: record it, don't stop):** the frame. It is recorded in the questions file. The owner reviews it, and the frame fixes are made, after Phase 4; don't wait for it and don't work on those fixes now.
- **G2, after Step 24:** everything. List the folders, the Owner screen checks in `unfinished-acceptance.md`, and the open questions below.

## Open questions, and what to do until they're answered

| Question | Until the owner answers |
|---|---|
| Like: star or heart? | Use the phone's **star** (the vision's ground rule: undecided things carry over from the phone). Put the icon in one place, `RiffIcons.like` / `likeFilled`, so the swap is one line. List it at G1. |
| Library columns with no data (playlist "Updated", artist "Followed") | Check what the account library parser actually fills (`$DD`). Hide a column with no data; never show "—" down a whole column. Note which ones you hid. |
| Smart Downloads | Desktop has no Smart Downloads (no code matches). Leave it out of the Downloads table; note it. |
| Sing in the player's … menu | Leave it out (the vision's choice). |
| Accent swatches | The phone's `AccentPreset` list. Desktop already has `AccentPresetTest`; use that list. |
| Placeholder wording | The phone's `strings.xml` wording wherever it exists, with "phone" changed to "PC". Where the vision quotes words, use them exactly. |
| Wi-Fi sync (35) and the Devices tile | **Not in this phase.** The feature isn't built. Don't add a Devices tile, a pairing screen or a remote player bar (rule 8, no fake success). Leave a code comment where the seventh tile will go. |
