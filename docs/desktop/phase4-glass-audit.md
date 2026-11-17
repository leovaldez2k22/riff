# Phase 4 glass audit (G1–G53)

Recovery R4.23, 17 November 2026. Every row comes from the glass catalogue in
[the Phase 4 briefs](phase4-briefs/README.md); the status says what this tree actually contains.
"Built and checked" means the surface is drawn through the Step 2 kit and its step's gallery image was opened and
checked. "Partly built / tuned this phase" means the surface is built but a later tuning or a deferred part of its step
is named in [phase4-status.md](phase4-status.md).

The one family is `RiffGlassRole` in `ui/glass/RiffGlassTokens.kt`; no screen draws its own glass, and Step 24 removed
the old `GlassRole` family, its lens, shader and Riff-drawn recording layer. The empty
`scripts/quality/glass-lint-baseline.txt` proves no old call remains.

## Surfaces

| # | Name | Spec | Step | Status |
|---|---|---|---|---|
| G1 | Sidebar panel (full and narrow) | `Chrome` | 6 | Built and checked |
| G2 | Sidebar search box | `Field` | 6 | Built and checked |
| G3 | Sidebar selected-item lens | `Control` (tab lens) | 6 | Built and checked |
| G4 | Sidebar playlist row hover | — (flat wash) | 6 | Built and checked |
| G5 | Title bar | — (black gradient) | 5 | Built and checked |
| G6 | Back / Forward buttons | — (icons over the gradient) | 5 | Built and checked |
| G7 | Player-bar pill | `Chrome` | 7 | Built and checked |
| G8 | Volume pill above the bar | `Popup` (with a `Control` slider thumb) | 7 | Built and checked |
| G9 | Player-bar like / lyrics / repeat / shuffle / Sing icons | — (icons on the pill) | 7 | Built and checked |
| G10 | Full player: like and … circles | `Pill` | 8 | Built and checked |
| G11 | Full player: output row (This PC, Cast, lyrics, queue, mini-player) | `Pill` | 8 | Built and checked |
| G12 | Full player: volume slider thumb | `Control` | 8 | Built and checked |
| G13 | Full player: the queue and lyrics slim strip | `Chrome` | 9 | Built and checked |
| G14 | Queue row hover, drag shadow | — (flat wash), the dragged row lifts as a `Card` | 9 | Built and checked |
| G15 | DJ order: Build up / Steady / Wind down | `Control` (segmented) | 9 | Built and checked |
| G16 | Mini-player: buttons and the pin | `Pill`, reading the mini window's own backdrop | 10 | Built and checked |
| G17 | Tray menu | `Popup`, frosted over the song's artwork (Step 10) | 10 | Built and checked |
| G18 | Home chips | `Chip` | 11 | Built and checked |
| G19 | Speed-dial and shelf paging arrows | `Pill` | 11 | Built and checked |
| G20 | Tile play-on-hover circle | `Pill` | 11 | Built and checked |
| G21 | Search drop-down | `Popup` | 12 | Built and checked |
| G22 | Search results: filter chips | `Chip` | 12 | Built and checked |
| G23 | Search results: top-result card | `Card` | 12 | Built and checked |
| G24 | Podcasts and Radio chips | `Chip` | 13 | Partly built / tuned this phase |
| G25 | Radio LIVE badge | — (solid pink, as on the phone) | 13 | Partly built / tuned this phase |
| G26 | Library chips | `Chip` | 14 | Built and checked |
| G27 | Library shortcut cards (Downloads, On this PC, Encore) | `Card` | 14 | Built and checked |
| G28 | Table header row (sticky) | `Chrome`, thin, Frost only | 14 | Built and checked |
| G29 | Table Type pill | `Chip` (small, not selectable) | 14 | Built and checked |
| G30 | Collection page: Shuffle, Save, Download, ⋮ | `Pill` | 15 | Partly built / tuned this phase |
| G31 | Collection page: Play | — (white solid pill, as on the phone) | 15 | Partly built / tuned this phase |
| G32 | Collection page: search field and Sort | `Field`, `Pill` | 15 | Partly built / tuned this phase |
| G33 | Artist page: Play, Shuffle, Subscribe, Radio | Play white solid; the rest `Pill` | 16 | Partly built / tuned this phase |
| G34 | Downloads chips and search | `Chip`, `Field` | 17 | Partly built / tuned this phase |
| G35 | Import drop zone and the review panel | `Card` (the drop zone with a dashed rim) | 17 | Partly built / tuned this phase |
| G36 | Blend panels | `Card` | 17 | Partly built / tuned this phase |
| G37 | Encore period switch | `Control` (segmented) | 18 | Built and checked |
| G38 | Encore top-list switch | `Control` (segmented) | 18 | Built and checked |
| G39 | Encore cards (number block, list, chart, sections) | `Card` | 18 | Built and checked |
| G40 | Account cards | `Card` | 19 | Partly built / tuned this phase |
| G41 | Settings: search field | `Field` | 19 | Partly built / tuned this phase |
| G42 | Settings: account row, Moods row, section tiles, bento tiles | `Card` with the section tint | 19 | Partly built / tuned this phase |
| G43 | Settings: switches, sliders, segmented | `Control` | 19 | Partly built / tuned this phase |
| G44 | Song menu, sub-menu, every context menu | `Popup` | 20 | Partly built / tuned this phase |
| G45 | Tooltips | `Popup` (small corner, no lens) | 20 | Partly built / tuned this phase |
| G46 | Shortcut panel | `Popup` over a veil | 20 | Partly built / tuned this phase |
| G47 | Dialogs | `Popup` over a veil | 21 | Partly built / tuned this phase |
| G48 | Sheets: sleep timer, speed, Cast, M4A | `Popup` | 21 | Partly built / tuned this phase |
| G49 | Sing pop-up | `Popup` | 21 | Partly built / tuned this phase |
| G50 | Selection bar | `Chrome` | 21 | Partly built / tuned this phase |
| G51 | Notices | `Popup` (pill) | 21 | Partly built / tuned this phase |
| G52 | Empty, offline and failed cards | `Card` | 22 | Partly built / tuned this phase |
| G53 | Loading placeholders | — (flat shapes with a shimmer) | 22 | Partly built / tuned this phase |

## What is not glass, on purpose

The title bar's black gradient, artwork and photos, text, table-row hover washes, the seek-bar track and lyrics stay
flat, as the catalogue says. `DesignLintTest` checks that a screen does not call `drawBackdrop` or the old glass roles,
and `RiffGlassKitTest` checks that each role registers exactly one Kyant reader at Full and none at Solid.
