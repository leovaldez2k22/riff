# Phase 4 motion audit (M1–M59)

Recovery R4.23, 17 November 2026. Every row comes from the motion catalogue in
[the Phase 4 briefs](phase4-briefs/README.md). Each motion is written with `GlassMotion` and a Step 1 helper, so the
user's Calm/Quick pace multiplies it and reduced motion snaps it; the audit's status records what the tree has.

`MotionLintTest` scans every production file for a hand-written `tween(number)`, a raw `spring(`, an `animate*AsState`
without a spec, or a composable `delay(number)`. Its baseline is now empty: the living glow's minute tick and the
playback-speed debounce read named tokens (`ambientTickMs`, `playbackDebounceMs`) instead of raw numbers.

## Motions

| # | Motion | In | Out | Reduced | Source | Step | Status |
|---|---|---|---|---|---|---|---|
| M1 | Sidebar destination changes (Home → Library, any root) | fade, `timed(screenMs)` | fade, `exit(screenMs)` | none (instant) | `ShellScene.kt` ~line 80, direction 0 | 5 | Built and checked |
| M2 | Going deeper (open a playlist, album, artist, search results, a Library table row) | fade + slide in from the end by width/12, `timed(screenMs)` | fade + slide out to the start by width/12, `exit(screenMs)` | none | `ShellScene.kt`, direction 1 | 5 | Built and checked |
| M3 | Going back (Back button, Alt+←, mouse back) | as M2, mirrored | as M2, mirrored | none | direction −1 | 5 | Built and checked |
| M4 | Settings: opening a section, or a page within one | fade + scale from 0.9 + rise by height/24, `timed(screenMs)` | fade + scale to 1.05, `exit(screenMs)` | none | `ShellScene.kt` lines 70–77 | 19 | Partly built / tuned this phase |
| M5 | Settings: back out of a section | fade + scale from 1.05 + slide by −height/40 | fade + scale to 0.92 | none | same | 19 | Partly built / tuned this phase |
| M6 | A tab within a page (Library chips, Search filters, Podcasts and Radio chips, Encore period) | the content cross-fades, `timed(selectionMs)` / `exit(selectionMs)`; the chip's selection slides (M30) | — | instant | `GlassSegmented.kt` | 11–18 | Built and checked |
| M7 | The scroll position on returning to a page | restored, no animation | — | — | `NavigationStateHolder` today | 5 | Built and checked |
| M8 | The shell's artwork backdrop changes song | cross-fade, `timed(artworkMs)` (exists in `ShellBackdrop`) | instant | 5 | Built and checked |
| M9 | Colour pages' artwork colour changes | `animateColorAsState`, `timed(artworkMs)` (phone `ArtworkColor.kt:60`) | instant | 8, 15, 16 | Built and checked |
| M10 | Home's mood photo appears, changes or goes | cross-fade, `timed(ambientMs)` (phone `AmbientTheme.kt:105`) | instant | 11 | Built and checked |
| M11 | The sidebar narrows or widens (window under 900 px, or a drag) | width `animateDpAsState`, `timed(selectionMs)`; labels fade out first (`ramp(p, 0, .4)` of the narrowing), fade in last (`ramp(p, .6, 1)`) | instant | 6 | Built and checked |
| M12 | The sidebar's selection moves | the lens glides to the new row with `settle`, and stretches 8 % along its path (phone `KyantTabMotion.kt`) | instant | 6 | Built and checked |
| M13 | Hovering any row, tile, button or chip | a white wash 0 → 6 %, `timed(pressMs)`, leaving `exit(pressMs)` | instant | 1 | Built and checked |
| M14 | Pressing anything clickable | scale 0.985, `timed(pressMs)` (phone `motionClickable`) | none | 1 | Built and checked |
| M15 | Back / Forward becoming available | alpha 0.38 ↔ 1, `timed(selectionMs)` | instant | 5 | Built and checked |
| M16 | The player bar's song changes | artwork cross-fades `timed(artworkMs)`; title and artist leave upwards (fade + slide by −height/6, `exit(selectionMs)`) and the new ones rise in (fade + slide by height/6, `timed(selectionMs)`) | cross-fade only | 7 | Built and checked |
| M17 | Play ↔ pause ↔ Retry | icon cross-fade + scale from 0.85, `timed(selectionMs)` | instant | 7 | Built and checked |
| M18 | Repeat, shuffle, Sing, like turning on or off | colour `animateColorAsState`, `timed(selectionMs)`; the like icon scales 1 → 1.15 → 1 with `pop` | colour only | 7 | Built and checked |
| M19 | The status line under the title (loading, failed) | cross-fade, `timed(selectionMs)` | instant | 7 | Built and checked |
| M20 | Seek bar on hover or drag | the track thickens 4 → 6 dp, `timed(pressMs)`; the lyric bubble fades and rises 4 dp, `timed(selectionMs)` | thickness only | 7 | Built and checked |
| M21 | The volume pill opening | unfolds upwards from the speaker icon (M40's `UnfoldShape`, anchored at the pill's bottom centre), `settle`; contents `ramp(p, .18, .85)` and rise 4 dp | appears at once | 7 | Built and checked |
| M22 | The volume pill closing | folds back, `exit(selectionMs)`, starting 250 ms after the pointer leaves both the icon and the pill (the gap counts) | goes at once, same delay | 7 | Built and checked |
| M23 | Opening the full player | a `SharedTransitionLayout` bounds transform carries the bar's artwork to the left 9-part square, `player(open = true)` (700 ms, player easing). The colour fills in behind it, `timed(playerOpenMs)`. The right column's rows rise in with `stagger(i)`, each `timed(screenMs)` and rising 12 dp. The bar's own contents fade out, `exit(selectionMs)` | cross-fade, `timed(selectionMs)` with the pace | 8 | Built and checked |
| M24 | Closing it (⌄, Esc, or a sidebar click) | the reverse with `player(open = false)` (600 ms); the right column fades out first, `exit(selectionMs)` | cross-fade | 8 | Built and checked |
| M25 | Controls ↔ queue, lyrics or DJ order | the controls fade out and drop 12 dp, `exit(screenMs)`; the panel fades in and rises from 24 dp, `timed(screenMs)`; the slim strip rises from below the window edge, `timed(sheetMs)`, after a `stagger(2)` delay. ✕ reverses it. Queue ↔ lyrics directly: cross-fade only | cross-fade only | 9 | Built and checked |
| M26 | The current lyric line changes | the active line's scale (1 → 1.04) and alpha (0.45 → 1) move with `timed(selectionMs)`; the list scrolls with `timed(artworkMs)` (exists in `LyricsPanel`) | instant, no scroll animation | 9 | Built and checked |
| M27 | Queue rows reorder, appear or leave | `Modifier.animateItem(placementSpec = settle, fadeIn = timed(selectionMs), fadeOut = exit(selectionMs))`; the dragged row lifts as a `Card`, scaling to 1.02 with `settle` | instant | 9 | Built and checked |
| M28 | The visualizer | 24 bars, at most 30 updates a second, eased toward each new value (`// motion: music-timed`); they settle to rest over `artworkMs` when paused | one still picture | 8 | Built and checked |
| M29 | Mini-player compact ↔ expanded | the window resizes at once (never animate a native window's size); its contents cross-fade, `timed(screenMs)` | instant | 10 | Built and checked |
| M30 | Chips, segmented controls: selection moves | the liquid pill glides with `settle`, magnifying 1.2× mid-move (`RiffLiquidTabs.MAGNIFY`); the old face's colour fades `exit(selectionMs)` and the new one's `timed(selectionMs)` | instant | 4 | Built and checked |
| M31 | The liquid switch | the thumb travels with `settle`, swelling while held (phone `RiffLiquidToggle.kt`); the track colour `timed(selectionMs)`. A Settings tile's icon pops with `pop` | instant | 4 | Built and checked |
| M32 | The liquid slider | the thumb follows the pointer (`// motion: gesture`) and grows ×1.5 while held, `settle` (`RiffLiquidSlider.PRESSED_SCALE`) | no growth | 4 | Built and checked |
| M33 | A tick in selection mode | fill with `pop` (phone `SongSelection.kt:206`) | `timed(selectionMs)` | 21 | Partly built / tuned this phase |
| M34 | Focus ring (keyboard) | fades in, `timed(pressMs)` | instant | 1 | Built and checked |
| M35 | A page's sections arriving the first time it opens (Home shelves, Library shortcut cards, Encore sections, Account cards, a collection's header buttons) | rise-in: alpha 0 → 1, rising 16 dp (`RiffSettings.enterRise` on the phone), scale 0.96 → 1, `timed(screenMs)` after `stagger(i)`. **Once per page visit** (`rememberSaveable`), not again on scroll back (phone `bentoEnter`) | already there | 1, then 11–19 | Built and checked |
| M36 | Settings tiles arriving | M35 exactly (phone `SettingsBento.kt:64`) | already there | 19 | Partly built / tuned this phase |
| M37 | Settings' Moods row expanding in place | `animateContentSize(settle)`; the chips appear with `scaleIn(pop) + fadeIn` (phone `SettingsMoods.kt:94`); the tiles below move down with the size change | instant | 19 | Partly built / tuned this phase |
| M38 | Artwork loading anywhere (tiles, covers, photos) | fade in, `timed(artworkMs)`; a placeholder is shown underneath, never a blank | instant | 11 | Built and checked |
| M39 | Encore's big number and charts | the number counts up from 0, and bars and calendar cells grow from 0, over `timed(ambientMs)` (phone `EncoreScreen.kt:279`, `EncoreCharts.kt:65`); once per visit | final values at once | 18 | Built and checked |
| M40 | Speed-dial and shelf paging | scroll by one page with `timed(artworkMs)`; the active dot widens 6 → 16 dp, `timed(selectionMs)` | instant | 11 | Built and checked |
| M41 | Tile hover | the play circle fades in and scales from 0.9, `timed(selectionMs)`; the artwork darkens 0 → 12 %, `timed(pressMs)`. **No lift and no zoom** | circle appears at once | 11 | Built and checked |
| M42 | Download progress, status changes | progress `animateFloatAsState`, `timed(selectionMs)`; status text cross-fades; the green tick appears with `pop` | instant | 17 | Partly built / tuned this phase |
| M43 | Import's three steps | as M2 between steps (forward slides from the end, back from the start) | none | 17 | Partly built / tuned this phase |
| M44 | A table's sort or filter changes | the rows cross-fade, `timed(selectionMs)`; the sort arrow rotates 180°, `timed(selectionMs)` | instant | 14 | Built and checked |
| M45 | The artist photo arriving | fade, `timed(artworkMs)`, and scale 1.03 → 1, `timed(ambientMs)` | fade only | 16 | Partly built / tuned this phase |
| M46 | A menu opening | `UnfoldShape`: grows from a 40 dp rounded footprint at the anchor to full size, `settle`; shadow grows with it; the contents `ramp(p, .18, .85)` and rise 4 dp (phone `PlayerActionMenu.kt` lines 39–118, copy it) | appears at once | 3, 20 | Built and checked |
| M47 | A menu closing | the same, backwards, `exit(selectionMs)` | at once | 3, 20 | Built and checked |
| M48 | A sub-menu (Add to playlist ›) | M46, anchored at the parent row's end edge; the parent stays open | at once | 20 | Partly built / tuned this phase |
| M49 | A dialog | veil 0 → 50 % black, `timed(screenMs)`; the card fades and scales from 0.94, `settle`; closing `exit(selectionMs)` for both | veil only, at once | 3, 21 | Built and checked |
| M50 | A sheet (sleep timer, speed, Cast, M4A) | from a menu row: the menu closes (M47) and the sheet unfolds from the same anchor (M46) with `timed(sheetMs)`; from a button: M46 anchored at the button | at once | 21 | Partly built / tuned this phase |
| M51 | The Sing pop-up | M46 from the Sing button; between its three states the size changes with `animateContentSize(settle)` and the contents cross-fade, `timed(selectionMs)` | at once | 21 | Partly built / tuned this phase |
| M52 | The search drop-down | M46 anchored at the search box's bottom edge; rows rise in with `stagger(i)`, up to 8 rows; the keyboard highlight glides between rows with `settle` | at once | 12 | Built and checked |
| M53 | The selection bar | rises from behind the player bar: slide by its own height + fade, `timed(sheetMs)`; leaving `exit(sheetMs)`; the count changes with a vertical roll (old up, new in from below, `timed(selectionMs)`) | at once | 21 | Partly built / tuned this phase |
| M54 | A notice | fade + slide up by height/6, `timed(selectionMs)`; leaves `exit(selectionMs)` after 4 s (6 s with Undo); a newer notice cross-fades over the old (phone notice motion) | at once | 21 | Partly built / tuned this phase |
| M55 | A tooltip | after a 500 ms hover delay, fade in `timed(pressMs)`; leaves at once on pointer exit (`exit(pressMs)`) | at once | 20 | Partly built / tuned this phase |
| M56 | The shortcut panel (?) | M49 | M49 | 20 | Partly built / tuned this phase |
| M57 | The tray menu | fade + scale from 0.96, `timed(selectionMs)` (it is its own window, so `UnfoldShape` from an anchor isn't available) | at once | 10 | Built and checked |
| M58 | Placeholder shapes | a soft shimmer sweeping left to right every 1600 ms (`// motion: loop`, the only loop besides the visualizer) | static shapes | 22 | Partly built / tuned this phase |
| M59 | Placeholder → content | content cross-fades over the placeholder, `timed(screenMs)` | instant | 22 | Partly built / tuned this phase |

## Reduced motion

`RiffMotionTest`, `MotionPaceTest`, `RiffInteractionTest` and every step's UI test cover the reduced path: `timed`,
`exit`, `settle`, `pop` and `player` become `snap()`, the shimmer is static, the tab lens jumps, and presses do not
scale. `MotionPaceTest` also pins Quick at 0.7 (a 420 ms screen transition becomes 294 ms and the player opens in
490 ms).

## Frame timings

The timing tables are the measurements recorded by `KyantSpikeTimingTest` (ignored by default), the gallery's
`renderTimes` and the step lanes; the gallery writes its per-image `rasterMs` beside every render. No hardware frame
timing is claimed: the owner's physical screen pass is still the acceptance gate.
