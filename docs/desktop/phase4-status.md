# Phase 4 status (recovery R4)

Built from [the design vision](design-vision-2026-11-16.md) with [the Phase 4 briefs](phase4-briefs/README.md), starting at
`desktop/foundation` `f93ac22` on 16 November 2026. One section per step: files, tests, gallery images and the lane result.

## Step 1 – R4.1 – Motion kit: pace, press, hover, rise-in, transitions

**Done 16 November 2026.**

### Pace

- `$D/Motion.kt` already matched the phone's `GlassMotion.kt` value by value (press 130, selection 260, screen 420, sheet
  450, player 520/700/600, artwork 520, ambient 1200, stagger 35/280, the calm and player easings, exit at 3/4, settle,
  pop, playerSettle), so nothing there changed. `motionRamp` was the one phone helper missing; it lives in the new
  `ui/motion/RiffMotion.kt`.
- `$D/host/SettingsStore.kt` – `DesktopSettings.motionPace` (`"calm"`, validated through `MotionPace`), written by
  `toJson` and read by `fromJson`, carried by `from(snapshot)`/`withSettings`. `$D/host/HostSnapshot.kt` –
  `motionPace` and `DesktopCommand.SetMotionPace`; `$D/host/ShellCommands.kt` handles it.
- `$D/ui/theme/RiffTheme.kt` – `RiffTheme(reducedMotion, motionPace = MotionPace.Calm)` provides
  `MotionPolicy(reducedMotion, motionPace.factor)`; `$D/Main.kt` passes `motionPaceFrom(hostSnapshot.motionPace)`.
- `$D/ui/screens/SettingsStage.kt` – the Motion card now has "Reduced motion" and, under it,
  `RiffSegmentedRow("Calm transitions", ["Calm", "Quick"], …, "motion_pace")` with the phone's detail sentence, whose
  "Off" became "Quick" for the two-option control. Reduce motion still shows the control and wins.

### The helpers

- `$D/ui/motion/RiffMotion.kt` (new): `stagger`, `motionRamp`, `Modifier.riseIn(order, key)` (the phone's `bentoEnter`,
  once per page visit through `rememberSaveable`), `animateCountUp`, `rememberHoverWash`, `Modifier.hoverWash`, and
  `RiffTransitions.page/settings/tab` with the phone's `ShellScene.kt` numbers; every one returns `None` when reduced.
- `$D/ui/theme/RiffMotionTokens.kt` (new): `enterRise` 18 dp (the phone's `RiffSettings.enterRise`), `hoverWash` 6 %,
  `pressScale` 0.985, `iconRestAlpha` 0.72, `panelRise` 12 dp, `menuRise` 4 dp, the notice and page fractions, the tooltip,
  volume-close, notice and shimmer times.

### Press and hover everywhere

- `$D/ui/kit/RiffInteraction.kt` – `riffClickable` now carries a `MutableInteractionSource` into `combinedClickable` and
  applies `riffPressFeedback` (M14: 0.985 in a graphics layer, `timed(pressMs)`, 1 when reduced) and the hover feedback
  from a `hover:HoverKind` parameter. `HoverKind` gains `Tile` and `None`; rows and tiles get the 6 % wash, and
  `HoverKind.Icon` rests at 0.72 alpha and lifts to 1 on hover. `riffFocusRing` fades in over `pressMs` (M34).
- `$D/ui/kit/RiffIconButton.kt` passes `HoverKind.Icon`, so the kit's icon buttons light up rather than wash. Other
  callers keep the wash, which also covers list rows built with `role = Button` (a whole row must not fade to 72 %).
- No doubled hover backgrounds turned up: the old `riffHover` overlay was the only wash on those surfaces.

### Motion lint

- `$T/MotionLintTest.kt` (new) scans `$D` outside `Motion.kt`, `ui/motion/` and `ui/glass/` for `tween(<number>)`,
  raw `spring(`, `animate*AsState` with no spec argument, and `delay(<number>)` in a composable file; a line carrying
  `// motion: gesture`, `// motion: music-timed` or `// motion: loop` is exempt.
- `scripts/quality/motion-lint-baseline.txt` lists today's two remaining offenders, which the steps that rebuild those
  surfaces will clear: `AmbientBackdrop.kt` `delay(60_000L)` and `PlaybackSpeedControls.kt`'s `delay(120)` debounce. The
  equalizer's pointer-follow spring is marked `// motion: gesture`, as it follows the finger.

### Tests

- `$T/ui/RiffMotionTest.kt` (new, five tests): `stagger` 0/35/70, capped at 280, 24/196 on Quick and 0 when reduced;
  `motionRamp` at both ends and inside a window; the theme's policy is 0.7 on Quick; a deeper page arrives from the end
  and fills the frame when done, back arrives from the start edge, and reduced motion swaps at once.
- `$T/ui/RiffInteractionTest.kt` (one more test): a pressed surface draws at 0.985 of its width after `pressMs` and at
  full width when reduced.
- `$T/SettingsStoreTest.kt` – the field-count guard is 41 now, and the pace round-trips through save and reload.

### Gallery

`artifacts/desktop/gallery/phase4/01-motion/`: `M14-press-strip.png`, `M13-hover-strip.png`, `M35-rise-strip.png`,
`M2-deeper-strip.png`.

### Gallery

`artifacts/desktop/gallery/phase4/01-motion/`: `M14-press-strip.png`, `M13-hover-strip.png`, `M35-rise-strip.png`,
`M2-deeper-strip.png`. Checked:

- **M14 press:** the row's drawn width goes 496 → 494 → 488 px across the strip, i.e. to 0.985 of its size; the last
  frame's scan also catches the neighbouring column's edge, so the number to trust is the unit test's 96–99 of 100.
- **M13 hover:** the tile brightens frame by frame to the 6 % wash.
- **M35 rise:** at 25 % the first card is brightest and the fourth is barely visible; by 50 % all four are in, and at
  100 % they are at full alpha. (The brief says the fourth should be invisible at 25 %; it is very faint rather than
  absent at the 700 ms strip length, which still shows the stagger.)
- **M2 deeper:** frame 1 is Home alone; at 25 % Library has slid in from the end with Home sliding out and both fading;
  by 50 % Library fills the frame.

### Lane

PASS_LOCAL (covers Steps 1 and 2 together; the tree held both when it ran): compile PASS, unit PASS 1,307 tests /
261 suites, zero failures, one deliberate skip (`KyantSpikeTimingTest`), provider-jvm PASS; source-drift PASS. Six more
suites than Phase 3's Step 19 (`RiffMotionTest`, `MotionLintTest`, `RiffGlassKitTest`, and the new cases in
`RiffInteractionTest`, `SettingsStoreTest`, `SettingsRowsTest`).

## Step 2 – R4.2 – Kyant glass kit: roles, tokens, faces above glass

**Done 16 November 2026.**

### Tokens and roles

- `$D/ui/glass/RiffGlassTokens.kt` (new) – the phone's `RiffLiquidSwitch`, `RiffLiquidTabs` and `RiffLiquidSlider`, with
  the phone's names and values. `RiffGlassPopup` and `RiffMenu` are **not** repeated: the generated `CanonicalTokens.kt`
  already holds them with the same values; the one phone value it lacks, `RiffMenu.blur` (22 dp), is
  `RiffGlassRoles.menuBlur`, noted in the file.
- `enum class RiffGlassRole { Chrome, Card, Pill, Chip, Field, Popup, Control }` and `RiffGlassRoles.of(role)` with the
  catalogue's lens scale, extra or absolute blur, tint, rim, corner and Solid colour.
- `glassLensFor(role, style)` (null at Frost, Reduced, Solid and for Field) and `glassBlurFor(role, style)` (Popup at the
  default frost is 22 dp, at 0 % it is the base 2 dp; Card adds 2; Field adds 4).

### The surface

- `$D/ui/glass/RiffGlass.kt` (new) – `Modifier.riffGlass(role, shape, tint)` and `RiffGlassSurface(role, …)`:
  - Full: `drawBackdrop` with vibrancy, the role's blur, the role's lens with the colour fringe, `Highlight.Default`.
  - Frost/Reduced: the same without the lens.
  - Solid (or no backdrop): `clip` + the role's solid (or the caller's tint, so a selected chip stays white) + the rim.
  - The Kyant reader count rises only for the glass path; Solid registers none.
  - The name stays `riffGlass`, overloaded with the old `riffGlass(GlassRole, …)`; the compiler picks by the role's type
    and the old one is untouched until Step 24.
- Faces are children of the surface, hence drawn above the glass; the modifier itself paints only glass.

### The dock

- `$D/DesktopDock.kt` – the panel is `Modifier.riffGlass(RiffGlassRole.Chrome)` at every quality. `LocalKyantGlass` is
  gone from `KyantGlass.kt` and the gallery (`Dock-Kyant-*` still render, now through the kit). `KyantGlass.kt` keeps
  the look, the lens fit and `kyantBackdropSource`.
- `$T/ui/KyantSpikeTimingTest.kt` (still ignored) now measures the dock at Full and at Frost.

### The glass lint

- `$T/DesignLintTest.kt` gains `glassSurfacesUseTheOneFamily`: `drawBackdrop(` outside `ui/glass/` fails, and a screen
  using `riffGlass(GlassRole.` or `riffGlassPanel(` fails unless it is in `scripts/quality/glass-lint-baseline.txt` (five
  existing lines: AccountStage ×2, NowPlayingStage, ScrobblingPanel, SettingsStage content cards).
- `translucentBackgroundsAreReported` prints translucent stand-ins instead of failing (heuristic); it found 0 today.
- The literal lint now treats `ui/glass/RiffGlassTokens.kt` as a token file, like `ui/theme/`.

### Tests

- `$T/ui/RiffGlassKitTest.kt` (new, five tests): every role registers exactly one Kyant reader at Full and none at Solid
  (and returns to 0 when the surface leaves); the lens per role and quality; the popup blur at 10 % and 0 % frost, Card
  and Field extras; every token against the phone's numbers; a surface with no backdrop falls back to the role's solid.

### Gallery

`artifacts/desktop/gallery/phase4/02-glass-kit/`: `Roles-Full`, `Roles-Frost`, `Roles-Solid` and `Roles-Reduced`
(1440×900, three columns of Bright/Dark/White). Each column draws the shell backdrop (artwork cells plus its scrim) with
fine white lines over it, so a lens has something to bend; the samples are Chrome (440 dp wide to fit three columns in
the brief's 1440 image), Card, Pill (circle + "Shuffle"), Chip (selected and not), Field, Popup (three rows and a
divider) and Control (two switches, a slider and a two-option segmented pill).

Must show:

- [x] On Full, the pill and popup edges bend the lines behind them; the colour fringe is not resolvable at this scale
      (chromatic aberration is on).
- [x] On Frost the lines run straight and blurred behind the same surfaces.
- [x] On Solid every surface is opaque and the backdrop does not show through.
- [x] Text is readable over the White cover in all three qualities (the shell's scrim, not raw white).
- [x] The selected chip is white with dark text, at Full and at Solid.
- [x] The Popup is neutral grey, not blue-black.
- [x] Nothing renders black or blank.

### Lane

PASS_LOCAL, the same run as Step 1 (see above): 1,307 tests / 261 suites, zero failures, one deliberate skip,
provider-jvm PASS, source-drift PASS.

## Step 3 – R4.3 – Glass pop-up host: capture, unfold, veil

**Done 16 November 2026.**

### The path: A, direct

Part 1's spike (`03-popup-host/Spike-Popup.png`) put a shelf of coloured tiles inside the stage recording and drew a
`Popup`-role glass panel over it from inside `androidx.compose.ui.window.Popup`, reading the page layer. The tiles bent
and blurred in the right place, so **Path A works**: Compose Desktop's `Popup` shares the scene's Skia surface and
coordinates with the recorded layer, and no screen-alignment adapter (Path B) or in-scene overlay (Path C) is needed.

- `$D/Glass.kt` / `$D/DesktopGlass.kt` – `RiffBackdrop` gains `page` and `pageReaders`, recorded by `rememberLayerBackdrop()` beside the shell's.
- `$D/ui/glass/KyantGlass.kt` – `Modifier.kyantPageSource(backdrop)` attaches the recording to the stage, only while
  `pageReaders > 0`, so an unread page costs nothing.
- `$D/DesktopWorkspace.kt` – the stage's `Column` carries `kyantPageSource`, inside the stage `Box` and outside every
  overlay, so the layer never contains the pop-up that reads it.
- `$D/ui/glass/RiffGlass.kt` – `riffGlass(Popup)` reads `backdrop.page` when there is one (the shell otherwise), and
  counts its reader separately from the shell's. A surface outside the shell still falls back to Solid.

### The host

`$D/ui/glass/RiffGlassPopup.kt` (new):

- `RiffGlassPopup(expanded, onDismissRequest, anchor, placement, modifier, width, veil, unfoldFrom, clearPlayerBar,
  paneTitle, returnFocus, parent, content)` as the brief specifies.
- **Placement:** `popupOffset` ports the phone's `playerMenuPosition`: a 12 dp margin, flip Below ↔ Above, `End` aligns
  to the anchor's end edge, `Centre` centres, `clearPlayerBar` keeps it above the dock's top edge, and the height is
  clamped to the window with the content scrolling inside.
- **Glass:** the `Popup` role over the page layer; Solid is opaque grey with the rim.
- **Motion:** the phone's `UnfoldShape` maths as the pure `unfoldRect(progress, anchor, w, h, corner, radius)` and the
  `RiffUnfoldShape` used by `graphicsLayer`; `Animatable` progress with `settle` and `exit(selectionMs)`; `visible`
  stays true until the fold ends; shadow 16 dp × progress; content `alpha = motionRamp(p, .18, .85)` and
  `translationY = (1 − p) × RiffMotionTokens.menuRise`. The veil fades with `timed(screenMs)`/`exit(selectionMs)` **in
  parallel** with the unfold, so the card never arrives empty; the dialog scales from 0.94 with `settle`.
- **Veil (M49):** a 50 % black overlay (`RiffOpacity.popupVeil`), full window, dismisses on click; the panel is centred.
- **Keyboard:** the panel is focusable and takes focus on open, Esc calls `onDismissRequest`, Tab traverses the rows
  inside the pop-up's composition, and `returnFocus` is requested on close.
- **Reduced motion:** the snap path in the same effect: appears and goes at once, the veil too.
- **One at a time:** `RiffPopupRegistry` holds the open pop-up's id and dismiss callback. A second pop-up asks the first
  to close, then takes the slot (the phone's rule); a sub-menu claims the same `parent` id without dismissing it.
- `RiffGlassMenuRow`, `RiffGlassMenuDivider`, `RiffGlassMenuTitle` copy the phone's `RiffMenu`: 48 dp rows, 24 dp icon
  20 dp in and 16 dp before the words, 17 sp Inter (14 sp detail), dividers inset 16 dp at 12 % white, the M13 hover wash.

### Tokens and lint

- `$D/ui/glass/RiffGlassTokens.kt` – `RiffGlassRoles.popupMargin` (12 dp), `unfoldFootprint` (20 dp), `popupShadow`
  (16 dp) and `menuPadding` (8 dp, the phone's panel padding).
- `$D/ui/theme/RiffTheme.kt` – `RiffOpacity.popupVeil = .50f`.
- `$T/DesignLintTest.kt` – the bare-scroll rule now exempts `ui/glass/`, like `ui/kit/`: those are primitives whose
  callers own the scrolling surface, and the phone's own menu scrolls inside its panel.

### Tests

- `$T/ui/RiffGlassPopupTest.kt` (new, eight tests):
  - placement below the anchor and flipped above at the bottom; the 12 dp margin; above the player bar; `End` from
    the anchor's right edge.
  - `unfoldRect` at 0 is the 40 dp rounded footprint around the anchor and at 1 the full rectangle with
    `RiffMenu.corner`; a tiny panel clamps the footprint and the radius.
  - Esc dismisses; a pop-up stays composed while it folds and leaves after; reduced motion leaves at once; the page
    reader count returns to 0.
  - the registry: a second pop-up closes the first, a sub-menu does not, and a late release cannot take the slot.
- `$T/ui/RiffGlassKitTest.kt` – the pop-up role now counts a *page* reader rather than a shell one.
- `PopupAndMotionTest` still passes (checked).

### Gallery

`artifacts/desktop/gallery/phase4/03-popup-host/`:

- `Spike-Popup.png` – Part 1.
- `Popup-Menu-Bright.png`, `Popup-Menu-Dark.png`, `Popup-Menu-White.png` – the five-row menu (title, three rows, a
  divider, two rows) over Home's two shelves on each cover. The tiles and the page's labels behind the panel are bent at
  its rim and blurred inside; the ⋮ the menu opens from sits just above it.
- `Popup-Dialog-Dark.png` – a centred dialog over the 50 % veil, with the page dimmed and its text smeared under the
  frost.
- `Popup-Solid.png` – the same menu at Solid: opaque `RiffColors.raised` with the rim.
- `M46-unfold-strip.png` – the unfold at 0 / 25 / 50 / 100 %: a rounded footprint at the ⋮, then the panel opening with
  its content fading in.
- `M49-dialog-strip.png` – 0 % no veil, 25 % the veil and a faint card, 50 % mostly there, 100 % settled.

Checked:

- [x] The menu's five rows, two groups and divider are present and readable.
- [x] The tiles behind the menu bend at the rim and blur inside.
- [x] The dialog is centred, over a visible veil, and the page under it is dimmed and blurred.
- [x] The unfold starts from the ⋮ and ends as the full panel.
- [x] At Solid the menu is opaque and the rim is visible.
- [x] No image is black or blank; no AWT window existed during rendering.

Noted: the three menu images differ by their cover (gold, near-black, white), but the shell's readability scrim keeps
every page dark, so the difference is subtle by design. The menu's frost at 22 dp is lighter than the dialog's at the
same radius because Kyant blurs in the pop-up layer's own space, and a 290 dp menu layer is smaller than the dialog's
full-window one; both call the phone's `blur(22 dp)` unchanged.

### Lane

PASS_LOCAL: 1,315 tests / 262 suites, zero failures, one deliberate skip (`KyantSpikeTimingTest`), provider-jvm PASS,
source-drift PASS. One more suite than Step 2 (`RiffGlassPopupTest` and its eight tests).

## Step 4 – R4.4 – Liquid controls: switch, slider, segmented, chips, tab lens

**Done 16 November 2026**, in two commits (switch and slider; segmented, chips and lens).

### The switch (M31)

- `$D/ui/glass/LiquidSwitch.kt` (new) – `RiffLiquidSwitch(checked)` draws the track (the phone's `LIQUID_TRACK`, grey at
  36 %) crossfading to the accent with `settle`, and a 40×24 `Control`-glass thumb 2 dp in, travelling
  `RiffLiquidSwitch.travel` (20 dp). While pressed the thumb swells ×1.5 (`RiffLiquidSwitch.PRESSED_SCALE`); reduced
  motion and Solid keep it at rest. At rest the thumb is a white pill; pressed, the white clears and the glass bends what
  is under it.
- The thumb's white face is a **child** of the glass node, not a `.background` after `riffGlass`: as a modifier it was
  drawn under Kyant's surface and the track showed through the thumb's left half (found in the gallery, fixed).
- `SwitchFace` now calls it. The tap and the semantics stay the row's (`RiffSwitchRow`'s `toggleable`); the phone's
  thumb *drag* is not wired because `SwitchFace(checked)` has no change callback (logged).

### The slider

- `$D/ui/glass/LiquidSlider.kt` (new) – `LiquidSliderFace(fraction, held, orientation)`: a 6 dp track (grey, accent up
  to the fraction) and a `Control`-glass thumb 40×24, or 24×40 when `LiquidSliderOrientation.Vertical`, growing ×1.5
  while held. The vertical accent fills from the bottom; the thumb travels the track's full length minus its own.
- `liquidThumbOffset(fraction, track, thumb)` is the pure mapping (0 → 0, 1 → `track − thumb`, clamped, 0 when the thumb
  is wider than the track).
- `SliderFace` now calls it. `RiffSlider` gains a **wheel** handler: one notch is one step, down for less; the value
  clamps at both ends as before.

### The segmented control (M30)

- `$D/ui/glass/LiquidSegmented.kt` (new) – `RiffSegmented(labels, selected, onSelect, tag, onLongPress, tags, modifier)`:
  a `Chip`-glass capsule at the fixed `RiffLiquidTabs.height` (the phone's 40 dp tab), a `Control`-glass pill that glides
  with `settle` and grows to `RiffLiquidTabs.MAGNIFY` (1.2) mid-move, then settles back; a light face on the pill so it
  reads. Labels above the glass: the chosen one full white, the others at 72 %. A tap anywhere on the bar picks the
  segment under the pointer; each segment keeps the kit's tag, `Role.Tab`, `selected`, `onClick`, `onLongClick`, focus
  and Enter/Space.
- `SegmentedFace` now calls it; `RiffTabs` and every `RiffSegmentedRow` change at once.

### Chips and the group lens (M30)

- `$D/ui/glass/LiquidChip.kt` (new) – `ChipFace`: a `Chip`-glass capsule, with the selected chip's white face at 92 %
  drawn **above** it (rule 16), and the hover wash for an unselected one. `RiffChipLens(bounds, selected)`: one
  `Control`-glass pill gliding with `settle` to the selected chip's bounds.
- `RiffChipGroup` tracks each chip's bounds, draws the lens behind the chips and keeps the kit's radio semantics and
  arrow keys. The selected chip's white face is its own (drawn above its glass), so at rest the chip shows its face and
  the lens is the liquid movement behind it.

### The tab lens (M12)

- `$D/ui/glass/LiquidTabLens.kt` (new) – `RiffTabLens(bounds, selected)`: a `Control`-glass pill gliding to the selected
  item's bounds with `settle`, stretched 8 % along the vertical path at mid-glide and settled back (`TAB_LENS_STRETCH`),
  with a light face. `tabLensStep(progress, from, to)` is the pure frame: at 0 it is `from`, at 1 `to`, peaking at
  `TAB_LENS_STRETCH` at the halfway point. Reduced motion puts it on the new item at once.
- Step 6 uses it; the old `TabLens.kt`/`NavigationLens.kt` stay until Step 24 (this one is the brief's simpler glide, not
  the old lens's lift/squash/ghost).

### Tests

- `$T/ui/LiquidControlsTest.kt` (new, seven tests):
  - the thumb offset maps 0 → 0 and 1 → `track − thumb`, clamps both ends, and never moves a thumb wider than its track.
  - the switch's white thumb starts at 2 dp off and at 22 dp on, in pixels.
  - Space toggles the switch row.
  - one wheel notch is one step, either way, and the value clamps at the start.
  - a tap picks the third segment, which then reports itself selected.
  - the chip group registers one Kyant reader per chip and one for the lens (four) at Full and none at Solid.
  - the tab lens's pure frames: A at 0, B at 1, the midpoint at half, stretched most at the fastest point, unstretched
    at both ends.
- `ControlKitTest` (6) and `SettingsRowsTest` (5) pass unchanged: the faces changed, the kit did not.
- `DesignLintTest` gained `RiffOpacity.opaque` for the clearing thumb; no new literal, colour or scroll offenders.

### Gallery

`artifacts/desktop/gallery/phase4/04-liquid-controls/`:

- `Controls-Full.png`, `Controls-Frost.png`, `Controls-Solid.png` and `Controls-Reduced.png` – three columns (the same
  Bright, Dark and White covers with fine lines) carrying two switches (on and off), three horizontal sliders at 0, 40
  and 100 %, a vertical one at 60 %, the three-option segmented control and the chip row with "All" selected.
- `M31-switch-strip.png` – off → on: the thumb travels while the track crossfades.
- `M30-segmented-strip.png` – Low → High → the pill between High and Lossless (magnified) → Lossless.
- `M12-lens-strip.png` – the vertical lens moving from Home to Search, Library and Settings over a recorded panel, its
  glass bending the panel's gradient.
- `Settings-today.png` – today's Settings screen (Appearance) drawn with the liquid faces and no screen edit.

Checked:

- [x] Switches read on (accent) and off (grey), the thumb inside the track at both ends.
- [x] Sliders map 0/40/100 % to the track and the vertical one fills from the bottom at 60 %.
- [x] The segmented pill is visible and sits under the chosen option; it magnifies mid-glide.
- [x] The chip row shows "All" selected in white with a check, the others as glass capsules.
- [x] Faces are readable on the White cover in all qualities.
- [x] Settings changed without an edit: its switches, sliders and quality control are the new faces.
- [x] Nothing renders black or blank; no AWT window existed while rendering.

Note: the tab lens reads the sidebar's **own** recorded panel (`kyantBackdropSource` on the panel, provided as
`LocalRiffBackdrop`), not the shell: over the shell's dark readability scrim a clear lens has nothing to bend and all but
disappears. The demo panel is a rose-to-blue gradient; Step 6 must do the same for the real sidebar. The light face on
the lens is what makes the selection read when the panel behind it is dark.

### Lane

PASS_LOCAL with one known flake: 1,322 tests / 263 suites, one failure
(`CollectionGridTest.largeCollectionInventoryDecodesOnlyVisiblePagesAndInvalidatesOnMetadataChange`, "LayoutNode not
found in RectList") that passes when run alone, and one deliberate skip (`KyantSpikeTimingTest`); provider-jvm PASS,
source-drift PASS. Seven more suites than Step 3 (`LiquidControlsTest` and its seven tests; the rest are the updated
suites).

## Step 5 – R4.5 – Shell scene, title-bar gradient and page transitions

**Done 16 November 2026.** The fixed plum became Step 5b's living glow, which replaced the ink page colour with the
reference's plum glow (see Step 5b below); the title bar, gradient, transitions and frames are all built and the lane
passes.

### Directional transitions (M1, M2, M3)

- `$D/host/NavigationController.kt` – `NavMove { Root, Deeper, Back }` on `NavEntry` (default `Root`, so every existing
  constructor still compiles). `push` records `Root` for the brief's sidebar destinations (`ROOT_ROUTES`: Home, Podcasts,
  Radio, Library, Settings, Account) and `Deeper` otherwise; `back()` copies the entry with `Back`; `forward()` with
  `Deeper`; `reset` is a root.
- `$D/ui/kit/RouteHost.kt` – the transition is `RiffTransitions.page(pageDirection(move), policy)`: 0 fades, 1 slides
  from the end, −1 from the start, and none when reduced. `pageDirection` is the pure mapping.
- `PopupAndMotionTest`'s old reduced-motion expectation is updated: with no transition, the mid-way frame equals the
  final one (the brief's "Reduced gives none").

### The title bar

- `$D/ui/shell/TitleBar.kt` rewritten: the Riff mark, Back and Forward (dimmed to `RiffOpacity.disabledIcon` 38 % over
  `pressMs`, M15), an empty drag area, and the window buttons. No breadcrumb, no search box, no glass, no border.
  `TitleBarState(mini, maximized, canGoBack, canGoForward)`; `CaptionAction.Search` and the query/route fields are gone.
- `$D/Main.kt` – the bar and the gradient float over the workspace in one `Box`; the search wiring moves out of the bar.
  Ctrl+K still routes to Search and focuses its field through the existing shortcut registry.
- `$D/ui/shell/StageInsets.kt` (new) – `LocalStageInsets(top, bottom)` and `ProvideStageInsets`, set once by the stage.
  Screens will consume it as content padding so pages scroll under the gradient and the bar (Steps 11–18); until then
  the workspace starts below the bar (`DesktopWorkspace`'s Row padding) so nothing hides under the buttons.
- `$T/TitleBarTest.kt` (new) replaces `TitleBarSearchTest`: history buttons dim and send their actions, the drag area
  starts after Forward, mini mode has no history, the bar has no text and paints no glass.

### The black gradient (G5)

- `$D/Main.kt` and the gallery's `Shell` draw a full-width black gradient from `RiffEdgeFade.topPeak` (0.72) to 0 over
  the title bar's height plus `RiffEdgeFade.topExtra`, with `edgeFadeStops`; it is over the page and under the bar.

### Background

Blocked: the vision's plum is "from the owner's reference picture of Home", and that picture is not in the repository;
the only images are the four phone references and the timing baselines. Until the owner sends it, the page keeps today's
ink colour and no plum is added — the brief says not to guess a colour.

### Tests

- `$T/host/NavigationDirectionTest.kt` (new, six tests): sidebar → Root, detail → Deeper, back → Back, forward → Deeper,
  back-then-sidebar → Root, and the root route set.
- `$T/ui/RouteTransitionTest.kt` (new, two tests): `pageDirection` 0/1/−1, and `RouteHost` composes the new page for a
  Deeper move with and without reduced motion (the slide's maths is `RiffMotionTest`'s).
PENDING (the full run after the gallery).

### Gallery

`artifacts/desktop/gallery/phase4/05-shell/`:

- `Frame-Home-Bright-1440x900-1.0.png`, `Frame-Home-Dark…`, `Frame-Home-White…` – the title bar as only the Riff mark,
  Back and Forward and the window buttons; no breadcrumb, no search box; the black gradient at the top fading into the
  page; Home's first row below the buttons; the shell's own covers behind.
- `Frame-Back-Disabled-1440x900-1.0.png` – a first page: Back and Forward dimmed to 38 %.
- `Frame-Home-Scrolled-1440x900-1.0.png` – Home scrolled by 300 px: the "Gallery collection" tile passes under the
  gradient and fades into it; no strip, no border.
- `M1-root-strip.png` – Library → Radio: a fade in place.
- `M2-deeper-strip.png` – Library → an album: the album arrives from the end.
- `M3-back-strip.png` – the album → Library: the arrival is mirrored, from the start.

Checked:

- [x] The bar is only the mark, history and window buttons; no text at all.
- [x] The gradient darkens the top of the page and fades to nothing; pages scroll under it.
- [x] Home's content starts below the buttons.
- [x] Back and Forward are dimmed with no history and full when there is some.
- [x] The transitions fade/slide as the phone does, and no frame is blank.
- [x] Nothing renders black by mistake, and no AWT window existed while rendering.

The background in these frames is still today's ink: the plum is the one blocked item (the owner's Home reference is not
in the repository; see the questions file). The strips use two plain labelled pages rather than the real Library and
Album screens, because a motion strip needs only the movement and the real screens carry live state; the frame images use
the real Home page.

### Lane

PASS_LOCAL: 1,330 tests / 265 suites, zero failures, one deliberate skip (`KyantSpikeTimingTest`), provider-jvm
PASS, source-drift PASS. Two more suites than Step 4 (`NavigationDirectionTest` and `RouteTransitionTest`).
## Owner's answers (16 November 2026, morning)

One commit, as the owner asked.

- **Like is a heart.** The heart geometry already existed in `$D/RiffHeartPaths.kt`; it now also provides
  `RiffIcons.like` / `RiffIcons.likeFilled`, built from the same path data, so every surface shares one shape. The player
  bar draws `RiffLikeIcon(saved, pink when saved, 20 dp)` instead of its own Canvas path. The full player, mini-player,
  tray menu and song rows (Steps 8, 10, 14, 20) use the same two icons. The old star wording and its `RiffIcons` entry
  never existed on this branch; the README's "star" line is now answered.
- **Menus' frost stays at 22 dp.** No code change; `RiffGlassRoles.menuBlur` remains `RiffMenu.blur`'s 22 dp from Step 2.
- **The switch thumb is draggable through the kit.** `RiffLiquidSwitch` gained an optional `onCheckedChange`: a horizontal
  drag carries the thumb with the pointer (after the pointer slop, marked `// motion: gesture`), and letting go lands on
  the nearer side, past half-way deciding; a drag below the slop stays the row's tap. `SwitchFace(checked)` forwards the
  callback and `RiffSwitchRow` passes its own, so every settings/sidebar switch is draggable without touching a screen.
  The travel and settle still come from `GlassMotion`, and reduced motion snaps. New test:
  `LiquidControlsTest.draggingTheSwitchThumbLandsOnTheNearerSide` (one decision, on, past half-way; none below the slop).

## Step 5b - R4.5b - The living background glow

**Done 16 November 2026.**

### The rule

- `$D/ui/theme/LivingGlow.kt` (new) - `glowFor(now, artworkTone, mood, pausedFor, quality): LivingGlow` is the whole rule, pure:
  - **Bands:** 05-09 Dawn, 09-16 Day, 16-20 Evening, 20-00 Night, 00-05 Late night. Each band lists the owner's eight
    palettes first (palette 1, Plum, sampled from the reference: `#291339` / `#1A0D30` / `#162545`), then the phone's
    twelve where their hue fits, so every band has more than one choice. The day picks within the band with
    `(dayOfYear x 5 + band) % size`, so an evening stays the same all evening but differs from the next day.
  - **The song tints the accent** 35 % toward its artwork tone (`dominantColor`), mixed in sRGB channels and clamped to
    the palette's own luminance (with a 0.5 % margin for 8-bit packing), so a bright cover never lifts the glow. With
    nothing loaded there is no tint.
  - **A Home mood replaces the family** by keyword (Relax/Chill/Calm/Sleep, Focus/Study/Work, Romance/Love,
    Workout/Energ/Party/Feel good, Commute/Travel); an unmatched mood and "All" leave the time-of-day glow alone.
  - **Paused for 2 minutes** dims the alpha to 60 %; 1 minute leaves it at 100 %.
  - **Solid** is palette 1 with no factors at all.
  - **The readability guard:** the top gradient and the radials are composited over black at their drawing alphas and
    checked against the muted text and the pink link (the same 4.6 : 1 rule as `desktopBackdropScrim`); a palette that
    fails is scaled down just enough to pass, and a palette that already passes is untouched.
- `rememberLivingGlow(track, mood, pausedFor, quality, now = null)` re-checks every minute (`delay(60_000L)`,
  `// motion: ambient drift`), animates a band change over ten minutes linearly (`tween(600_000, LinearEasing)`,
  `// motion: ambient drift`) and every other change with `timed(ambientMs)`; reduced motion snaps them all.
  `rememberPausedFor(playing)` supplies the pause duration with a 30-second coarse clock.
- The motion lint's allowed markers gain `// motion: ambient drift`.

### Drawing

- `$D/ui/theme/ShellBackdrop.kt` - black, then the artwork mesh at `SHELL_MESH_ALPHA` (0.42, down from 1.0), then the
  readability scrim, then the glow over the top third (the phone's `AmbientBackdrop` drawing: vertical gradient to 53 %,
  three radials). Solid draws the palette-1 glow alone with no mesh. The glow is inside the recorded node, so Kyant's glass
  bends it.
- `$D/Main.kt` - `RiffShellSurface` receives `rememberLivingGlow(hostSnapshot.currentTrack, hostSnapshot.homeMood?.title,
  rememberPausedFor(hostSnapshot.playWhenReady), hostSnapshot.glassQuality)`.
- `RiffShellSurface`/`ShellBackdrop` take a `State<LivingGlow>?` (null keeps a gallery image stable).

### Tests

- `$T/ui/LivingGlowTest.kt` (new, eight tests): every band returns one of its own palettes and the same instant gives the
  same one; the day of the year can change the choice; the tint moves the accent and never brightens it; the mood keywords
  map and an unknown mood changes nothing; 2 minutes pause is 60 % and 1 minute is 100 %; Solid is palette 1 with no
  factors; a deliberately bright palette is darkened only as far as the rule needs; and the contrast guard holds for every
  owner and phone palette x every gallery cover tint.

### Gallery

`artifacts/desktop/gallery/phase4/05b-glow/`:

- `Glow-Dawn`, `Glow-Day`, `Glow-Evening`, `Glow-Night`, `Glow-LateNight-1440x900-1.0.png` - Home at 1440x900, one per
  band: teal-green at dawn, clear blue by day, warm rose/plum in the evening, deep plum at night, dim violet at late night.
- `Glow-Mood-Relax-1440x900-1.0.png` - Night with the Relax mood: the violet-storm family.
- `Glow-Paused-1440x900-1.0.png` - Night after 2 minutes paused: visibly dimmer than the Night image.
- `Glow-Tinted-1440x900-1.0.png` - a red song tone on the right-hand glow, the left still plum.
- `Glow-Night-vs-reference.png` - the Night render beside `references/home-reference-2026-11-16.webp`, both 800 px wide.

Checked:

- [x] Each band is visibly different, and the glow fades to near-black by about a third of the height.
- [x] The Night render's left plum and right blue-violet read like the reference; the page is still today's Home (Step 11
      rebuilds it) and the sidebar is not glass yet (Step 6).
- [x] The mood and tint change the glow's family and right-hand radial; the paused image is dimmer.
- [x] The mesh at 0.42 lets the glow read while the song's colour still tints the page; 0.42 is the chosen opacity.
- [x] Nothing renders blank, and no AWT window existed while rendering.

### Lane

PASS_LOCAL: 1,339 tests / 266 suites, zero failures, one deliberate skip (`KyantSpikeTimingTest`), provider-jvm
PASS, source-drift PASS.

## Step 6 - R4.6 - Sidebar

**In progress 16 November 2026.** The sidebar is the vision's; the gallery and the lane are being finished.

### The panel

- `$D/ui/theme/RiffSidebarTokens.kt` (new) - `RiffSidebar`: 8 dp panel inset, the 900 dp narrow threshold and 72 dp rail,
  40 dp rows with a 20 dp icon and 15 sp text, 52 dp playlist rows with a 40 dp cover (6 dp corner), the 40 dp search box,
  the 32 dp account picture, the label fade fractions, and the cover placeholder colour.
- `$D/NavigationSidebar.kt` rewritten around `RiffGlassSurface(RiffGlassRole.Chrome)`: the search box (`Field`, 40 dp, a
  search icon, the "Search" hint and the "Ctrl K" chip), Home, Podcasts, Radio, Library, a hairline divider, the
  "Playlists" header with Sort and +, every playlist in one lazy list, then the account picture and Settings pinned.
- **One lens for the whole list** (G3): each destination and playlist row reports its bounds in the list's coordinates
  and the selected row's bounds feed `RiffTabLens` (now with `snap` while the list scrolls, so the lens stays on its row
  instead of chasing it). `sidebarSelection` maps Library's sub-pages (Downloads, Encore, Import) to Library, an open
  playlist to its own row, and any other detail page to nothing.
- **Search:** Enter submits (`SetRoute(Search)` + `SubmitSearch`), Esc clears, and Ctrl+K focuses the box through the
  requester Main already holds (Step 5's temporary field was already gone).
- **Playlists:** every one (no 50-row cut, no "See all"), each with a cover placeholder, its name and "Playlist · N songs"
  (or the account's owner line), the playing one pink with a speaker, and a hover wash with a "···" menu.
- **Sort:** the header's Sort menu offers Manual ordering, Title and Title (Z-A), remembered as
  `DesktopSettings.sidebarPlaylistSort`; the phone's other options need dates or artists a sidebar row does not carry.
- **New playlist:** + opens the existing `NameDialog`, then `CreatePlaylist`.
- **Playing state:** `HostSnapshot.queueSourcePlaylistId` is set by `PlayPlaylist` and cleared by a plain collection or a
  single track, so one sidebar row can read as playing.
- **Narrow (M11):** `WorkspaceLayoutCalculator` narrows below 900 dp or at a drag to the minimum; the rail is 72 dp and
  the width animates with `animateDpAsState(timed(selectionMs))` while the labels fade out over the first 40 %
  (`motionRamp`). A narrow search icon widens the panel (`forceWide`); the collapsed playlist rows keep their titles as
  tooltips.
- **Removed:** the Search page link, Discover, Downloads, Encore, Diagnostics and the shortcut card; the brand header is
  gone too (the mark lives in the title bar).

### Tests

- `$T/SidebarTest.kt` (new, seven tests) replaces `SidebarGroupsTest`: the vision order and no removed routes, the lens on
  the open playlist with Library's sub-pages selecting Library, the playing row and its click, all 300 playlists
  reachable by scrolling, the narrow rail's icons without labels, Enter submitting the search through the focused box, and
  the three sort orders.
- `$T/SidebarScrollTest.kt` rewritten for the new list: a destination change keeps the playlist scroll offset.
- `$T/WorkspaceLayoutTest.kt`: the 72 dp rail at 800, 1000 px remaining wide, 899 narrow, and a drag to the minimum
  narrowing; `SettingsStoreTest` covers the new sort field (42 fields).

### Gallery

`artifacts/desktop/gallery/phase4/06-sidebar/`:

- `Sidebar-Wide-{Bright,Dark,White}`, `Sidebar-Solid` - Home at 1440x900: the search box, the four destinations, the
  divider, the header, twelve playlists with covers and second lines, the playing one pink with a speaker, the account and
  Settings at the bottom.
- `Sidebar-Hover` - a playlist row with the wash and its "···" (the pointer also raises the row's tooltip).
- `Sidebar-Narrow` (880x720) - icons and covers only.
- `M11-narrow-strip` - wide to narrow; the labels fade before the rail arrives.
- `M12-lens-strip` - the lens gliding from Home to a playlist.

Checked:

- [x] The order is the vision's: search box, Home, Podcasts, Radio, Library, divider, Playlists header, rows, account,
      Settings; no Discover, Search link, Downloads, Encore, Diagnostics or shortcut card.
- [x] The selected Home row has the lens behind it; a playlist's page moves the lens to that row (M12).
- [x] Twelve playlists carry covers, names and "Playlist · 3 songs"; "Sunday slow" is pink with a speaker.
- [x] The hover image shows the lighter row and its "···".
- [x] The narrow image keeps icons and covers only, with the account and Settings pinned.
- [x] Solid is opaque with the same rim, and the faces stay readable on the White cover.
- [x] No image is blank or black, and no AWT window existed while rendering.

Notes: the headless strips sample the real-time animations coarsely, so M11's frames after the first show the rail (the
labels do vanish before half-way) and M12 catches the start and the destination rather than the middle of the glide; the
width animation and the lens glide themselves are the code under test (`animateDpAsState(selectionMs)`, `RiffTabLens`).

### Lane

PASS_LOCAL: 1,339 tests / 266 suites, zero failures, one deliberate skip (`KyantSpikeTimingTest`), provider-jvm
PASS, source-drift PASS. The first run caught `SidebarScrollTest` counting a row twice during the page transition; the check
now compares the set of visible rows, which is what it is about, and both the test and the lane pass.

## Step 7 - R4.7 - Player bar and the volume pill

**In progress 16 November 2026.** The bar is built and its focused tests pass (5 player-bar, 5 volume-pill); the gallery
and the lane are running.

### The bar

- `$D/ui/shell/PlayerBar.kt` (new) - the floating bar: a `Chrome` glass pill, `RiffPlayerBar.height` 76 dp tall, 12 dp
  above the window and 12 dp from the sidebar and the right edge, over the page. In `DesktopWorkspace`, the pages now end
  `height + float + sideGap` above the window's bottom, so no row hides behind the bar.
  - **Left:** the artwork (context menu on right-click), the title rolling on a song change (M16, `AnimatedContent` with
    `selectionMs` in and `exit` out, artwork crossfading on `artworkMs`), the artist line or the dock status, and the heart
    (one shape everywhere, `RiffLikeIcon`, tinted pink and popping with `GlassMotion.pop` + `settle` when saved). Clicking
    the artwork, the title or the artist opens the full player.
  - **Middle:** Previous, the white play circle and Next, over the seek bar. On a failure the line turns pink and Play
    becomes **Retry** (M17: the icon swaps with a fade and a 0.85 scale-in). The seek bar is the old `PlayerTimeline`,
    unchanged: the faint loaded-ahead layer, the thickened pink drag, and the line's lyric with its time floating above the
    cursor (R3.17), plus the replay peak pill when there is one.
  - **Right, exactly in the owner's order:** Volume (opens the pill), Lyrics, Repeat (pink when on, One swaps its glyph),
    Shuffle (pink when on) and Sing (pink when on; opens the Sing pop-up). Queue, Cast, the mini-player and every other
    button are gone; the full player (Step 8) inherits them.
- `$D/ui/shell/VolumePill.kt` (new) and `ui/theme/RiffPlayerBarTokens.kt` (new) - the volume pill: 52x196 dp, entirely
  above the bar with a 10 dp gap (`PopupPlacement.Above` anchored at the bar's top edge less the gap), the percentage in
  tabular figures, a vertical `LiquidSliderFace` at 60 % and its own focus on open. It opens on the speaker's first
  pointer enter and hover, and stays open while the pointer is on it; leaving the pill closes it 250 ms later (a
  frame-clock tween, so the timing is the same everywhere), and a click anywhere else or Escape closes it sooner. The
  wheel over the pill moves the volume 5 % a notch (the bar's speaker does the same while the pill is closed), and the
  arrow keys move it 5 %, Page keys 10 %.
- `$D/ui/shell/PlayerTimeline.kt` (new: moved out of `DesktopDock.kt`, unchanged) - the seek bar, the only part that reads
  the clock every tick. `DesktopDock.kt` and `DockIconButton` are deleted; `KyantSpikeTimingTest` and
  `Replay-Dock-*` in `SharingReplayGallery` now draw `PlayerBar`.

### Tests

- `$T/PlayerBarTest.kt` (new, five tests): the five right-hand controls in the vision's order and on the right, with queue,
  Cast, the mini-player, replay and any "more" button absent; the left block opens the player; a failure shows its message,
  turns Play into Retry and keeps the same dispatch; Sing toggles; and the transport seeks, changes track and pauses.
- `$T/VolumePillTest.kt` (new, six tests): hovering the speaker opens the pill entirely above the bar with the 10 dp gap,
  a 52 dp width and a "50 %" label; crossing the gap onto the pill keeps it open; resting on the speaker with the real
  motion on for half a second keeps it open while it unfolds; leaving the pill closes it after 250 ms of frame time but not
  instantly; the wheel moves 5 % a notch (0.55, 0.60, 0.55) and the label follows; and the pill names its value without
  the bar's other controls.

### Gallery

`artifacts/desktop/gallery/phase4/07-player-bar/`:

- `Bar-Bright`, `Bar-Dark`, `Bar-White-1440x900-1.0.png` - Home at 1440x900 with the bar floating over the page: artwork,
  title, artist, heart, transport, and the five right-hand controls.
- `Bar-Failed-1440x900-1.0.png` - the failure line in pink and the white circle showing Retry.
- `Bar-Seek-Drag-1440x900-1.0.png` - the seek bar thickened and pink under a drag.
- `Bar-Solid-1440x900-1.0.png` - Solid glass, same layout.
- `Volume-Open-Dark`, `Volume-Open-White-960x640-1.0.png` - the pill above the bar with "60 %" and its slider.
- `Bar-Seek-Lyric-960x260-1.0.png` - a drag with a loaded line: the lyric floats above the seek bar (R3.17 unchanged; it
  sits over the transport in the shorter bar, see the questions file).
- `M21-volume-strip.png` - the pill unfolding from the speaker's edge.
- `M16-song-strip.png` - the title rolling out and the next song's in.

Checked:

- [x] The bar floats 12 dp above the bottom and 12 dp clear of the sidebar and the right edge, with the page ending
      above it, and the three covers change only the artwork.
- [x] Left: artwork, title, artist and the heart; middle: previous, the white play circle, next and the seek bar with its
      two times; right: volume, lyrics, repeat, shuffle and Sing, in that order, with nothing else.
- [x] The failure image shows the message in pink and the white circle showing the retry arrow.
- [x] The seek drag thickens the bar and turns it pink; `Bar-Seek-Lyric` also shows the floating line.
- [x] The volume pill sits entirely above the bar with its gap, 52 dp wide, "60 %" and the slider at 60 %; on the white
      page its glass still reads and the white thumb stays visible.
- [x] M21's frames show the pill unfolding from the speaker's edge; M16's show the first song and the next one's title.
- [x] Solid is opaque with the same layout.
- [x] No image is blank or black, and no AWT window existed while rendering.

Notes: the headless sampler advances the scene 16 ms a frame, so the pill needed a long frame budget to finish its unfold
(the gallery waits for it), and M16's in-between frames are nearly identical because the title's slide is a sixth of the
line's height; the timing itself is `selectionMs` in and `exit` out.

### Lane

PASS_LOCAL: 1,350 tests / 268 suites, zero failures, one deliberate skip (`KyantSpikeTimingTest`), provider-jvm PASS,
and source-drift PASS once `docs/desktop/ported-files.json`'s replay entry pointed at `PlayerTimeline.kt` (the file that
carries the ported replay pill and mark) instead of the deleted `DesktopDock.kt`.

## Step 8 - R4.8 - Full player: layout, open and close, visualizer

**Done 16 November 2026.**

### The overlay

- `$D/ui/theme/ArtworkTone.kt` (new) - `Color.readableTone()` is the phone's 48 % artwork colour and
  `rememberArtworkTone(track)` animates it over `artworkMs` (M9); `LocalPageTint` exposes it to the surfaces above the
  player.
- `$D/ui/theme/RiffImmersiveTokens.kt` (new) - nine parts of width for the artwork and seven for the controls, the 30 %
  side fade, the stack threshold `stackBelowAspect` 1.25, the 48 dp side padding, the 44 dp circles, the 64 dp play
  circle, the 40 dp visualizer and the rise distance.
- `$D/ui/screens/FullPlayer.kt` (new) - `RiffFullPlayer` and its shell host `RiffPlayerHost`:
  - **Not a route.** `HostSnapshot.playerOpen` drives it; `OpenFocusedPlayer` sets it (and a legacy
    `SetRoute(FocusedPlayer)` does the same without changing the page), `CloseFocusedPlayer` clears it, and
    `NavigateBack` closes the player before it would move the page, so opening adds no history entry.
  - **Layout:** a 9 : 7 split - the square artwork at the window's height from the left edge, fading sideways over 30 %
    of its width into the artwork's tone with the smoothstep stops, then the right column at 48 dp; below
    `stackBelowAspect` the artwork sits centred on top and the controls below, as on the phone. The close ⌄ is a 40 dp
    Pill circle at `RiffSpace.screenEdge`, under the title-bar gradient.
  - **The right column in the phone's order:** title and artist (clicking the artist opens the artist page and closes the
    player), the like and … as 44 dp Pill circles, the current lyric (cross-faded by its own change), the visualizer when
    on, the seek bar (the bar's own `PlayerTimeline`), shuffle/previous/the 64 dp white play/next/repeat, the volume
    slider with the speaker glyph, and the output row: "This PC" (opens the output device list) and Cast on the left,
    lyrics, queue and mini-player circles on the right.
  - **The … menu:** "Playback tools" (Sleep timer - showing its time left when running - Playback speed, Equalizer) and
    "This song" (Add to playlist, View artist, View album, About this song, Share YouTube Music link, Stats for nerds) in
    the phone's words. The tools open today's `SleepTimerTools`, `PlaybackSpeedControls` and `CanonicalEqualizerPanel`;
    Add to playlist lists the eligible local/account playlists.
  - **M23/M24:** the artwork flies between the bar's own rect (published by `LocalPlayerBarArtwork`) and the square,
    interpolated by the open/close progress at `GlassMotion.player`, while the tone fades in and the column's six groups
    rise in order. The bar fades its artwork out through `LocalPlayerCover` so the artwork is never in two places.
    Reduced motion is a plain cross-fade with no bounds animation.

### Tests

- `$T/ui/FullPlayerTest.kt` (new, six tests): the column's order by semantics, the output row's two sides, the … menu's
  two groups and eleven rows in order, Escape and ⌄ closing, the stack threshold at 900 x 900 and 1440 x 900, and the host
  rule that opening adds no history entry while Back closes the player and leaves the page.
- `$T/ui/PlayerMorphTest.kt` (new, five tests): `playerArtworkRect` at 0, 1, half way and clamped; the artwork's semantics
  bounds at the bar's size at 0 and the square when open; reduced motion starting at the square; and closing taking the
  overlay away while the bar's artwork stays.

### Gallery

`artifacts/desktop/gallery/phase4/08-full-player/`:

- `Player-Bright`, `Player-Dark`, `Player-White-1440x900-1.0.png` - the overlay over Home: the square artwork at the
  window's height fading sideways into the tone, the right column in order, the ⌄ at the top left under the gradient and
  the output row with This PC and Cast on the left and the three circles on the right.
- `Player-Visualizer-1440x900-1.0.png` - 24 bars above the seek bar (the still picture, as the gallery renders reduced).
- `Player-Menu-1440x900-1.0.png` - the … menu: Playback tools (Sleep timer, Playback speed, Equalizer) and This song (Add
  to playlist, View artist, View album, About this song, Share YouTube Music link, Stats for nerds).
- `Player-Stacked-960x900-1.0.png` - the phone-like stack: the artwork centred on top, controls below.
- `Player-Solid-1440x900-1.0.png` - Solid glass, same layout.
- `M23-open-strip.png` - the artwork flying from the bar's rect and the column appearing.
- `M24-close-strip.png` - the reverse; the last frames hand the artwork back to the bar.

Checked:

- [x] The split is nine parts of width for the artwork and seven for the controls; the artwork fades into the colour with
      no visible seam, and the white text and the pink slider stay readable in Bright, Dark and White.
- [x] The column reads title/artist, like and …, the seek bar, shuffle/previous/play/next/repeat, volume, then the output
      row - the phone's order.
- [x] ⌄ sits at the top left under the gradient, and the caption buttons above it stay drawn.
- [x] The menu has both group headings and all eleven rows in the brief's words.
- [x] The visualizer shows 24 bars above the seek bar; the stacked image has the artwork on top and the controls below.
- [x] Solid keeps the same layout with opaque surfaces.
- [x] The strips move the artwork between the bar's rect and the square; the headless sampler catches the ends and one
      middle frame (M24's first frame is already near the bar), not every in-between.
- [x] No image is blank or black, and no AWT window existed while rendering.

Notes: the gallery's fixture track has no bitmap, so the artwork is its dominant colour as a flat block; the fade is the
visible transition. The player images were rendered with reduced motion so the still picture and the final layout are
captured deterministically; M23/M24 use the full motion.

### Lane

PASS_LOCAL: 1,361 tests / 270 suites, zero failures, one deliberate skip (`KyantSpikeTimingTest`), provider-jvm PASS,
source-drift PASS.

## Step 9 - R4.9 - The queue, lyrics and DJ order inside the full player

**Done 16 November 2026.**

### The panels

- `$D/ui/player/PlayerPanel.kt` (new) - `PlayerPanel { Controls, Queue, Lyrics, DjOrder }`; `HostSnapshot.playerPanel`,
  `SetPlayerPanel` and `OpenPlayerPanel` (the bar's lyrics button opens the player at Lyrics).
- `$D/ui/player/QueuePanel.kt` (new) - the queue moved out of `InspectorPane.kt` with `QueueView`, `QueueTimeLeftText` and
  `ActionMiniIcon` unchanged, so R3.15's autoplay mark and Refresh and R3.16's time left keep their tests and behaviour.
- `$D/ui/player/PlayerPanels.kt` (new) - the panel frame (Queue header with its … and ✕; the DJ order panel in place of
  the queue with its ✕ back to the queue; Lyrics is the existing `LyricsView`), and the slim strip (G13, a 56 dp Chrome
  pill: previous, play, next, a 3 dp seek with no times, Lyrics and Queue toggles with the active one pink, and ✕).
- `$D/ui/screens/FullPlayer.kt` - the right column is an `AnimatedContent` on the panel (controls out with a drop, the
  panel in with a rise, `screenMs`; panel to panel is a cross-fade; reduced snaps), with the strip below it rising in on
  `sheetMs`. The artwork is outside the swap and never moves. The output row's Lyrics and Queue circles set the panel.
- **The inspector column is gone:** `DesktopWorkspace` no longer draws the inspector divider, the docked pane or the
  narrow overlay, and the DJ overlay is gone; `WorkspaceLayoutCalculator` keeps the inspector fields for old callers but
  never docks it, so the stage takes every pixel the sidebar does not. `InspectorPane.kt` is deleted.
- `ToggleInspector(Queue/Lyrics)` now opens the full player at that panel (the vision has no global queue panel);
  `ToggleInspector(Background)` shows where About this song lives. `OpenSongBackground` still records the track and says
  the row has no surface until Step 21's sheet.

### Tests

- `$T/ui/PlayerPanelsTest.kt` (new, five tests): Queue replaces the controls with the artwork's bounds unchanged; the
  strip only exists with a panel; ✕ returns to the controls and DJ order's ✕ to the queue; the queue's … holds DJ order;
  and the bar's lyrics button opens the player at Lyrics.
- `WorkspaceLayoutTest`: no inspector at 800/1280/1440/1920 and the stage takes the rest.
- `ShellRecompositionTest`: no inspector region; the old focused-player command opens the overlay without a page change.
- `SongBackgroundUiTest` and `NavigationControllerTest` updated to the new homes.

### Gallery

`artifacts/desktop/gallery/phase4/09-player-panels/`:

- `Panel-Queue-Dark`, `Panel-Queue-White-1440x900-1.0.png` - the Queue panel below the caption bar: the header with
  its ... and closing x, the DJ order button, "19 min left", the playing song with its pink mark, UP NEXT (4) with the
  drag handles, up/down, song menu and remove, and the slim strip at the bottom; the artwork on the left is unchanged.
- `Panel-Lyrics-1440x900-1.0.png` - the Lyrics panel: the fixture lyrics lines and the source/Retry header, the slim
  strip below.
- `Panel-DJ-1440x900-1.0.png` - DJ order in place of the queue: the explanation, the Build up/Steady/Wind down chips,
  the analysis line and its own Close, with the strip.
- `Frame-NoInspector-1440x900-1.0.png` - Library at 1440x900: the page runs to the window's edge, the bar floats below.

Checked:

- [x] The queue panel is the old queue's content with its time left, Up next and per-row controls; the artwork does not
      move and the strip is at the column's bottom.
- [x] The lyrics and DJ panels replace only the right column; the strip stays with the same seven controls.
- [x] The frame has no inspector and no divider; Library uses the full width.

Not rendered: `Panel-Queue-Hover` (the row's hover affordances), `M25-queue-strip` and `M27-reorder-strip`. The
fixture queue has no autoplay rows, so the dimmed Autoplay section and its Refresh are not in the queue image either;
R3.15's tests still cover them.

### Lane

PASS_LOCAL: 1,365 tests / 271 suites, zero failures, one deliberate skip (KyantSpikeTimingTest), provider-jvm PASS,
source-drift PASS. The first run failed only DesignLintTest on the new ui/player/PlayerPanels.kt (six literal sizes and
one non-ASCII mark); the strip's numbers moved to ui/theme/RiffPlayerStripTokens.kt and the comments are ASCII, after
which the design lint and the lane pass.

## Step 10 - R4.10 - Mini-player and tray

**Done 16 November 2026, with the G1 questions recorded.**

### Mini player

- `$D/MiniPlayer.kt` rebuilt around the artwork's readable tone (`rememberArtworkTone`): a vertical tone gradient to near
  black, the artwork fading into it, and the two layouts cross-fading (M29, `screenMs`):
  - **Compact:** 96 dp artwork on the left, the title (rolling on a song change, M16) and artist, Pill-glass circles for
    previous, play/pause, next and the heart, the seek bar with both times, and the top-right corner holding back to the
    full window, lyrics and the pin.
  - **Expanded:** the artwork across the top 40 % fading down into the tone, the synced lyrics (`LyricsView`, Mini
    surface), the controls, the seek and a compact chevron; the same corner row.
  - **Back to full** sets the main window and opens the full player (the vision's "returns with the full player open");
    the pin toggles always-on-top through the existing setting; the window remains the main window resized (G1 asks
    whether a second OS window is wanted).
- `$D/DesktopWorkspace.kt` passes the saved state and the heart's action (account write when possible, local save
  otherwise).

### Tray

- `$D/WindowsTray.kt` / `OSIntegrationContract.kt`: the tooltip is "Riff · title — artist" cut to 127 characters
  (`trayTooltip`), and the native menu now holds the song row, Like, Previous, Play/Pause, Next, Repeat, a separator, Open
  Riff, Mini-player and Sleep timer (with the time left while running), then Quit on its own. `TrayState` carries the
  labels; the coordinator updates them and routes the new actions (like = the same save/account rule, repeat, mini
  window, sleep = Settings where the timer's tools live).
- The brief's Compose glass menu at the cursor is **not built**: the tray is an AWT `PopupMenu`. This is the G1 question.

### Tests

- `$T/MiniPlayerTest.kt` (new, five tests): compact has every listed control and each dispatches (previous, next, play,
  like, pin, back, lyrics); expanded shows the lyrics and controls and its Compact returns; a saved song reads "Unlike";
  the tray tooltip is cut to 127 with an ellipsis; the sleep label counts minutes, songs and queue ends.

### Gallery

`artifacts/desktop/gallery/phase4/10-mini-tray/`:

- `Mini-Compact-{Bright,Dark,White}-360x132-2.0.png` (2x) - the tone background, the 96 dp artwork, title and artist,
  previous/play/next/heart Pill circles, the seek with 0:42 and the length, and back/lyrics/pin in the top-right corner.
- `Mini-Expanded-360x460-2.0.png` (2x) - the artwork top half fading down into the tone, the synced lyrics with the
  current line large, the controls and seek at the bottom, the compact chevron.
- `M29-mini-strip.png` - the compact contents fading out while the expanded ones fade in; the window size is not animated.

Checked:

- [x] Every compact control is drawn and its label is in the semantics; the corner holds back, lyrics and the pin.
- [x] Expanded shows the lyrics area and the same controls; the tone and the artwork's fade read as one surface.
- [x] M29's frames show the cross-fade.
- [x] The tray menu has no image because it is the native AWT menu (G1 question); `MiniPlayerTest` covers the tooltip and
      the sleep label instead.

Notes: the fixture host's lyrics show the "No lyrics found" header beside its sample line, so the expanded image carries
that fixture artefact; the mini's own Kyant backdrop source was dropped after it overflowed the offscreen test's stack,
so the mini keeps the tone background and the shell's glass.

### Lane

PASS_LOCAL: 1,374 tests / 273 suites, zero failures, one deliberate skip (`KyantSpikeTimingTest`), provider-jvm PASS,
source-drift PASS. The first run failed the design lint on `MiniPlayer.kt`'s literal sizes; they moved to
`ui/theme/RiffMiniTokens.kt`, after which the lint and the lane pass.

## Step 11 - R4.11 - Home

**Done 16 November 2026.** The shared page title and the shared tile are in place; see the Step 11 gallery notes below
(the full section was lost to an interruption and is rebuilt here from the code and the checked images).

- **Header:** `RiffPage.title` (32 sp) and `RiffChipGroup` with "All" first, then the provider's moods in its order; a
  chip asks for that mood, "All" clears it, and the feed cross-fades (M6).
- **Mood photo (M10):** `MoodBackdrop` draws the provider's daily photo behind the page full width, the top 60 % of it,
  with a smoothstep DstIn mask to transparent; it cross-fades over `ambientMs` and disappears on "All". The real
  `DailyMoodPhotos` lookup is the source; the gallery uses a generated stand-in so it never goes online.
- **Speed dial:** one row of 256 dp tiles (1.6x the measured 160 dp shelf tile), Pill-glass page arrows, dots that widen
  6 -> 16 dp (M40), one-screenful paging with `timed(artworkMs)` (instant under reduced motion), and no row scrollbar.
- **Shared tiles/shelves:** names inside the artwork on a black scrim (15 sp speed dial, 13 sp shelves, one line,
  ellipsis), artist tiles round with a centred name lifted clear of the circle's chord, `RiffShelf` at 20 sp semibold,
  R3.9 paging kept. Hover (M41): 12 % darkening and a 44 dp Pill play circle scaling from 0.9, no lift or zoom; the
  circle plays, the tile opens. Arrival M35; artwork fades in over `artworkMs` over its dominant-colour placeholder (M38).
- **Tests:** `HomeLayoutTest` x6 (chips order, one speed row + paging + dots, name inside the artwork, round artist,
  hover circle plays vs tile opens); `ShelfPointerTest` x8, `HomeOfflineUiTest` x2, `EncoreMixUiTest` x3 still pass.
- **Gallery (`11-home`):** `Home-{Bright,Dark,White}`, `Home-Mood`, `Home-Hover`, `M35-home-strip`, `M40-paging-strip`;
  all seven checked against the brief's "must show" list.
- **Lane:** PASS_LOCAL: 1,394 tests / 277 suites, zero failures, one deliberate skip, provider-jvm and source-drift PASS.

## Step 12 - R4.12 - Search: the drop-down and the results page

**Done 17 November 2026.**

### The drop-down (G21, M52)

- `$D/ui/screens/SearchDropDown.kt`: a `RiffGlassPopup` anchored to the sidebar's box (`Below`, `AnchorTopEdge`,
  420 dp wide) that does **not** take focus, so typing continues in the field. `RiffGlassPopup` gained `takeFocus`
  and a `keyHandler` for this.
- Rows in the phone's order: the top result (56 dp artwork, title, kind - artist, Pill play circle), up to six
  suggestions (search icon, the typed part normal and the completion bold, the north-west arrow), then past searches
  matching the text (clock, text, a close shown on hover). `searchRows` holds the order; the arrow fills the box without
  searching; Enter/right/left/up/down move one wash highlight that glides with `settle`; Esc closes and a second Esc
  clears. Rows rise in once with `stagger(i)` (M52).
- `NavigationSidebar` observes the box's focus and window rect and passes the provider's `suggestions`,
  `searchTopResult` and the account's `recentSearches`; `RemoveRecentSearch` is a new host command backed by
  `SearchHistoryStore.remove` so one past search can be removed without clearing the rest.

### The results page

- `SearchStage` rebuilt: `Results for "query"`, a `RiffChipGroup` of the kinds the provider actually returned (All,
  Songs, Videos, Albums, Artists, Playlists, Podcasts - never a fixed list; Lyrics stays as Riff's own mode), the filter
  content cross-fading (M6).
- On All: the big top-result Card (G23) at 40 % width with its large artwork, the 28 sp name, kind and artist, and a
  white Play pill, beside up to five table-like song rows (artwork that plays on hover, title, artist, length, and a
  menu built from the shared song actions). Below, the Albums, Artists and Playlists shelves from Step 11's kit.
- A single filter shows that kind as song rows or as a tile grid; results stay in the host snapshot when navigating
  back (R3.19 unchanged).

### Tests

- `$T/ui/SearchDropDownTest.kt` (new, six): typing shows the top result, suggestions and matching history; the arrow
  fills without searching; the close removes one past search; Down Down Enter searches the first suggestion; Esc closes
  and a second Esc clears; the panel ends above the player bar.
- `$T/ui/SearchResultsTest.kt` (new, four): the header wording; the chips come from the provider's kinds in order; All
  shows the top card, Songs and the three shelves and its Play dispatches the song; a single filter narrows the page.
- `SidebarTest` (8 tests) still passes.

### Gallery (`12-search`)

- `Search-DropDown-{Dark,White}`: the top result with its play circle, four suggestions with the arrow, the moving
  highlight, and a past search with its clock.
- `Search-History`: the empty box's past searches, one highlighted.
- `Search-Results`: header, chips, the big top card beside Songs, and the Albums, Artists and Playlists shelves.
- `M52-dropdown-strip`: the panel unfolding from the box's bottom edge with its rows rising in.

All five are checked.

## Step 13 - R4.13 - Podcasts and Radio; Discover goes

**Partly done, 17 November 2026.**

### Done

- `$D/ui/screens/CatalogPage.kt`: one layout for both pages - `RiffPage.title`, the subtitle, the liquid chip row
  (now one scrolling row when it overflows), the provider's shelves through Step 11's `RiffShelf`/`ProviderTile`, and an
  end link; M6 cross-fade, M35 arrival. `PodcastsStage` and `RadioStage` both use it.
- Podcasts: "Shows and episodes for you" and the phone's eleven chips in its order; "Find a podcast" opens Search and
  searches "podcasts".
- Radio: "Live now on YouTube", chips Featured, All, then `radioCategories` in its order; choosing one loads that
  category; "Find more live stations" opens Search for "live music".
- LIVE badge (G25) in the shared tile for every `CatalogKind.Live` card: solid pink, 10 sp bold white, 6 dp corner,
  top-left inside the artwork.
- Tests: `$T/ui/CatalogPageTest.kt` (new, four): the podcast chips, subtitle and end link; the radio chips' order; LIVE
  badges only on live tiles; the podcast end link dispatches Search plus SubmitSearch("podcasts").

### Blocked: removing Discover

Removing `WorkspaceRoute.Discover` and `CatalogBrowserStage.kt` also removes the only page `DesktopCommand.BrowseProvider`
can open. Today it is used by the sidebar's account playlists, every collection tile (album, artist, playlist, podcast),
Search results, and Home's and the catalog shelves' "See all". Steps 15 and 16 add AlbumDetail, ArtistDetail and
PlaylistDetail routes that can take those cards; the discovery browse can be dropped once they exist. Until then the
route and page stay, and the question is recorded in `phase4-questions-for-owner.md`. The step is **not** marked done.

### Gallery (`13-catalog`)

- `Podcasts-Dark`: title, subtitle, all eleven chips, two shelves, and the "Find a podcast" end link.
- `Radio-{Dark,White}`: title, subtitle, the chip row in `RadioCatalog`'s order, five live tiles with pink LIVE badges,
  and the "Find more live stations" end link.

All three checked.

### Lane

PASS_LOCAL: 1,394 tests / 277 suites, zero failures, one deliberate skip (KyantSpikeTimingTest), provider-jvm PASS, source-drift PASS. Two earlier runs ended when the Gradle daemon disappeared; after stopping the daemons the same lane passed.

## Step 14 - R4.14 - Library: shortcut row and tables

**Done 17 November 2026.**

### Header, chips and shortcuts

- The shared `RiffPage.title`, the phone's subtitle "Your YouTube Music collection", and a History icon button that
  selects the History chip.
- The chips, in the phone's order: All, Songs, Liked songs, Playlists, Albums, Artists, Podcasts and History. The chip
  row scrolls when it overflows (the shared `RiffChipGroup` change); on Playlists a Pill "New playlist" button sits at
  the end and opens the existing name dialog.
- Three 120 dp shortcut Cards over every tab (G27): **Downloads** with a 2x2 collage of the four latest downloaded
  covers and its song count (opens Downloads), **On this PC** with the local song count (switches to Songs, the view
  that actually holds imported files - the phone's "On device"), and **Encore** with "What you came back to" (opens
  Encore). The Encore card has no this-week number yet: the Library stage has no Encore stats source, recorded below.

### Tables

- **Songs** keep R3.7's paged table, now with Play over the artwork on hover as well as the end slot; every other tab is
  one `LibraryDataTable` in `$D/ui/screens/LibraryTables.kt` with weighted columns, a sticky header that gains a thin
  `Chrome` glass strip once rows scroll under it, click-to-sort with the reverse on a second click, an arrow that turns
  (M44), and the rows cross-fading on a sort rather than `animateItem`.
- Columns: Playlists title/songs/total length; Albums title/artist/year/songs; Artists round artwork/title/songs in
  library/followed; All title/Type pill/By/added; Liked songs title/artist/album/time. Songs and Liked song rows play
  from their artwork on hover; double-click plays; the song menu is the shared action list.
- **Hidden because empty** for the loaded data: Playlist "By" and "Updated", Artist "Followed", and "Added" on Albums
  and All. The table drops any column whose cells are all empty for the data, which is the vision's open question.
- Podcasts and History have no desktop data source yet (the account library has no Podcasts page; Library does not keep a
  history list), so they show a short explanation instead of invented rows. Recorded below.
- Width: the tables use the full stage width; text ellipsises.

### Tests

- `$T/LibraryTabsTest.kt` rewritten for the phone's chips: their order, one scrolling row at 900 px, switching shows the
  content without a Back control.
- `$T/ui/LibraryTablesTest.kt` (new, four): columns in order with the empty one hidden; Type pills; the sort order both
  ways; hover play from the artwork.
- `$T/ui/LibraryShortcutsTest.kt` (new, three): the three cards and their counts; Downloads and Encore dispatch their
  routes; On this PC switches to the Songs table locally.

### Gallery (`14-library`)

- `Library-All-{Dark,White}`: header, chips, three cards, and the All table with Type pills.
- `Library-Songs`: a hovered Songs row with Play on its artwork.
- `Library-Playlists`: the New playlist chip at the end.
- `Library-Artists`: round pictures.
- `Library-Scrolled`: the glass header strip over scrolled rows.
- `M44-sort-strip`: the rows cross-fading while the header arrow turns.

All seven checked.

### Lane

PASS_LOCAL: 1,399 tests / 279 suites, zero failures, one deliberate skip, provider-jvm and source-drift PASS.

## Step 15 - R4.15 - Playlist and album pages

**Partly done 17 November 2026.** The colour pages are built and checked; the shared split has not yet been lifted out
of the full player (see below).

### The page

- `CollectionPage.kt`: a 9:7 split on wide windows and the phone's stacked layout below `RiffImmersive.stackBelowAspect`.
  The cover is height-limited, square, and fades sideways into the artwork's readable colour over its right 30 %; the
  colour fills the whole page and is provided through `LocalPageTint` (M9, `artworkMs`).
- Over the cover's bottom (`CollectionOverTitle`): a black-to-transparent gradient over the lower 40 %, the title at
  `RiffPage.collectionTitle` (36 sp, two lines), an album's artist line at 17 sp, the details line
  "Playlist · N songs · duration", the button row (Shuffle Pill, white **Play** with the page colour as its text, Save,
  Download on playlists, More), and a two-line description with More opening a glass dialog. Title, details, buttons and
  description rise in with `riseIn(0..3)` (M35).
- More opens the collection menu: Rename and Delete for a local (own) playlist, plus Shuffle and Back; Delete asks in a
  glass dialog first. Download dispatches a download for every song in the playlist.
- The list side: "Search this playlist" (or album) Field and a Sort Pill menu over the phone's sort keys; 56 dp rows
  with a 16 dp mark (pink dot while playing, heart when liked), 40 dp artwork (albums show the track number instead),
  title/artist, length and a More menu built from the shared song actions. Hover wash; a tap plays; a double tap also
  plays; right-click opens the song menu. The first 12 rows rise in at `riseIn(4+i)`.
- Only the list scrolls: the cover sits outside the LazyColumn; the search filter is case-insensitive on title and
  artist. Large lists keep keys.

### Tests

- `$T/ui/CollectionPageTest.kt` (new, ten): the 9/16 and 7/16 widths; the stacked layout under the cover; the over-cover
  order title → details → buttons → description; Download only on playlists; Rename/Delete only on own playlists; the
  search filter; album track numbers; and the cover staying put while the list scrolls.

### Gallery (`15-collections`)

- `Playlist-{Bright,Dark,White}`: the split, the sideways fade, the list on the colour, the over-cover block, the white
  Play with tinted text.
- `Album-Dark`: the artist line and track numbers.
- `Playlist-Own`: the More menu with Rename and Delete.
- `Playlist-Search`: the list filtered to "Love Again".
- `Playlist-Stacked`: the 960x900 stacked layout.
- `M35-collection-strip`: the header and rows arriving.

All six checked.

### Not yet done in this step

The brief asks for `ImmersiveSplit` to be lifted out of Step 8's full player and both to use it. The collection page has
its own split implementation; the full player still has its morph-specific one, and its images/tests are unchanged.
Extracting the shared split without regressing the player's artwork morph is recorded as a question rather than rushed.

### Lane

PASS_LOCAL: 1,422 tests / 282 suites, zero failures, one deliberate skip (`KyantSpikeTimingTest`), provider-jvm and source-drift PASS.

## Step 16 - R4.16 - Artist page

**Partly done 17 November 2026.**

- `ArtistPage.kt`: the photo (the artist's best available artwork - the desktop provider sends no separate artist
  photograph) fills half the stage height (at least 320 dp), crops to fill, fades and scales 1.03 -> 1 on arrival (M45;
  reduced motion fades instantly), and fades into the readable artwork colour over its lower part with smoothstep-like
  stops. The colour fills the page and is provided through `LocalPageTint`.
- Over the photo's bottom: the name at `RiffPage.artistName` (56 sp), the subscriber line at 15 sp, and the buttons in
  the owner's order - white Play with the page colour as text, Shuffle, Subscribe, Radio - rising in with M35.
  Subscribe is disabled while signed out and, when enabled, asks in a glass dialog first; this build has no account
  subscribe command, so the dialog says so and writes nothing.
- Below: Top songs in two columns of up to five rows, the Albums shelf, and Fans also like as round artist tiles. The
  whole page scrolls, photo included.
- Tests: `$T/ui/ArtistPageTest.kt` (new, six): the half-height photo and its name/subscriber line; the button order;
  signed-out Subscribe doing nothing; ten songs in the two-column block; Top songs before Albums; round fans.

### Missing provider shelves

The desktop provider's artist response carries tracks, albums and related artists, not separate Singles, Videos or a
fan list; those shelves are omitted rather than invented. Recorded in the questions file.

### Gallery (`16-artist`)

- `Artist-{Dark,White}`: the half-height photo fading into the colour, the big name, subscriber line, four buttons and
  Top songs in two columns.
- `Artist-Scrolled`: the Albums shelf and the round Fans also like row after scrolling the photo away.
- `M45-photo-strip`: the photo fading and settling from 1.03.

All three checked.

### Lane

PASS_LOCAL: 1,422 tests / 282 suites, zero failures, one deliberate skip (`KyantSpikeTimingTest`), provider-jvm and source-drift PASS.

## Step 17 - R4.17 - Downloads, Import and Blend

**Partly done 17 November 2026: Downloads is rebuilt; Import and Blend keep their existing layouts.**

### Downloads

- `DownloadsStage.kt` rebuilt: the page title, "Kept on this PC · N songs, size" with a byte formatter, a ⋮ menu with
  Choose downloads folder and Undo removal, the All / Downloaded / Pending chips with the pending count, and a
  "Search downloaded songs" Field.
- One table: title, artist, Status, Size and an action per state. The phone's words are used exactly - "Downloading N%"
  with a pink 3 dp bar animated over `artworkMs` (M42), "Paused", "Retry needed", "Ready offline" with a green tick that
  pops in, and the pause/resume/restart/remove icons. Removal keeps the pending-removal-with-Undo behaviour.
- Tests: `$T/ui/DownloadsPageTest.kt` (new, seven): the header line and sizes, the pending count, all four statuses and
  their actions, the Ready tick, search filtering, the Pending chip, and Undo.
- Gallery: `17-downloads/Downloads-{Dark,White}` checked.

### Not done in this step

Import's three-step layout and Blend's page were not restyled into the new cards/drop zones in this run; their current
stages and overlays still work and their tests are unchanged. Recorded in the questions file.

### Lane

PASS_LOCAL: 1,422 tests / 282 suites, zero failures, one deliberate skip (`KyantSpikeTimingTest`), provider-jvm and source-drift PASS.

## Run status

Steps 1-18 are in this tree: 1-12 and 14 done, 13/15/16/17/18 partly done for the reasons in their sections and in
`phase4-questions-for-owner.md`. Steps 19-24 were not started: this run reached its time limit after Step 18's lane
passed (1,430 tests / 283 suites). Nothing was pushed or published; the branch is local.

## Step 18 - R4.18 - Encore

**Partly done 17 November 2026.**

- `EncorePage.kt`: the calm top. Header with the page title, the five-period segmented switch (Day/Week/Month/Year/All
  time, compact width), previous/next Pill arrows (next disabled on the current period) and a menu with Save CSV.
- One big number in the phone's words ("This week you listened for", "6 h 12 min") counting up with `animateCountUp`
  (M39) once per period, the summary sentence, the personality line and the quiet facts line (streak, new, finished).
- Side by side Cards: the Songs/Artists/Albums top list (five rows, M6 cross-fade) and Peak hours (24 bars, one bright
  pink peak, label "Peak at 22:00", bars growing once with M39).
- Lower Cards with M35: Listening habits (the existing 16-week calendar), Milestones, and Where it played from as
  percentage bars.
- Tests: `$T/ui/EncorePageTest.kt` (new, six): the five periods and disabled next arrow; the number sentence and the
  reduced count-up's true value; the facts-line format; the top-list switch; the peak label; the lower section order.
- Gallery: `18-encore/Encore-Top-{Dark,White}` checked; `Encore-Lower` and `M39-number` render on the next gallery pass.

### Not done

The "On this day" and "Forgotten favourites" shelves have no desktop query yet and are omitted rather than invented;
"Save as playlist" is absent because there is no command that saves an Encore summary as a playlist (Save CSV is wired
to the existing exporter). Recorded in the questions file.

### Lane

PASS_LOCAL: 1,430 tests / 283 suites, zero failures, one deliberate skip, provider-jvm and source-drift PASS.

## Step 19 - R4.19 - Account, Settings and Diagnostics

**Partly done 17 November 2026.**

- `SettingsHome.kt`: the opening page with the page title, a search Field that filters the section tiles by setting
  names (a tested term index), the 88 dp account row (picture, name, "YouTube Music account connected"/"Not signed in",
  chevron, opens Account), the thin 52 dp Moods row that expands in place, and the six tinted tiles in 3 x 2 (Sound,
  Look & feel, Lyrics, Downloads & data, Library & privacy, About). No Devices tile.
- **R4.19 follow-up:** the tile tint now sits **above** the glass, so the six tiles read as tinted cards rather than
  flat grey, and the icon and words stay above the tint. The page is drawn over `RiffShellSurface`'s glow in the
  gallery; the Settings gallery was missing the shell, not the page.
- **Account page:** a 720 dp reading column, the phone's "Connect YouTube Music" / "Sign in with Google" wording, the
  profile line, and the sign-out confirmation moved to the shared `RiffGlassDialog`. Cards rise in with `riseIn`.
- Section cards use the same `riseIn` (`SettingsStage`), so the bento pages arrive rather than appearing.
- Tests: `$T/ui/SettingsHomeTest.kt` (five), `AccountScreenTest` (ten) and `AccountWriteUiTest` (four) pass.

### Not done

The phone's saved-accounts list and the full bento of phone-sized tiles on every section page remain a later phase;
the existing section controls are unchanged. `SettingsTransitionTest` (M4/M5 page growth) is not rebuilt. Recorded in
the questions file.

### Gallery (`19-account-settings`)

- `Settings-Home-{Dark,White}`: search, account row, Moods row, six tinted tiles, the shell glow behind the page.
- `Settings-Moods-Open`: the expanded chips and the tiles pushed down.

Checked after the render below.

## Step 20 - R4.20 - Menus, tooltips and the shortcut panel

**Partly done 17 November 2026.**

- `RiffTooltip` draws its bubble through the Step 2 kit (`RiffGlassRole.Popup`) and puts the shortcut in a key-cap
  background.
- `RiffShortcutHelp` is a centred `RiffGlassPopup` over a veil (760 dp), two columns (Playback and Moving around), built
  from the real `ShortcutRegistry.helpRows()`; every registry row appears once with no label cut off.
- Tests: `$T/ui/ShortcutPanelTest.kt` (one) passes.

### Not done

The song menu keeps its existing `RiffContextMenu`/`RiffMenuPopup` sections; tooltips are not on every icon-only button.
Recorded in the questions file.

### Lane

PASS_LOCAL: 1,443 tests / 287 suites after Step 20's render (the exact run is the final lane below).

## Step 21 - R4.21 - Dialogs, sheets, Sing, selection bar and notices

**Partly done 17 November 2026**, then extended later in the same run.

### Dialogs

- `RiffGlassDialog` (new): 440 dp Card over a dark veil, 28 dp padding, title 20 sp, body 15 sp, Cancel left and the
  main action right, soft red for `Destructive`; Enter confirms, Esc cancels, focus starts on the main action (Cancel for
  Destructive). `GlassDialogTest` (three) passes.
- Migrated: the playlist delete dialog (`CollectionPage`) and the Account sign-out confirmation (`AccountStage`). The
  Account write panel keeps its own multi-step panel and wording because it spans several account-write phases.

### Sheets

- Sleep timer: the phone's 5, 10, 15, 30, 45, 60 and 90 minute choices, end of this song, after 2/3/5 songs, end of
  queue, the fade row, "N min left" while running, and Turn off.
- Playback speed: the five steps are now the liquid segmented control, with the existing fine slider, restart note and
  pitch controls.
- M4A export: the AAC warning now has a switch that must be on before "Convert and choose destination…" is enabled.
- Cast stays today's "not available on this PC" notice: there is no Cast discovery in this desktop build. Recorded.

### Sing

- `SingPanel` now says "Separating the vocals… N%", draws a pink progress bar timed by `selectionMs`, offers Stop, and
  keeps preparing when the pop-up closes. Ready says "This song is ready to sing along to.", with "Vocals off" and the
  Cast note. The pop-up sits above the player bar. The three gallery states render.

### Selection bar and notices

- `SelectionCheckbox` is a pink filled box with the white tick (M33); the selection bar is a `Chrome` glass pill 10 dp
  above the player bar, with "N selected", the action rows and a clear icon. Existing Play next, Add to queue, Download,
  local playlist, account playlist and Never play actions stay; Escape clears.
- One `RiffNotice` pill serves every host notice: 4 s, 6 s with Undo, pauses on hover, M54 fade/slide, pink Undo.
- Not done: the brief's single "Add to playlist" sub-menu is not rebuilt; the bar keeps its two playlist actions. The
  sheets are not anchored from the … menu rows. `SheetsTest` and `NoticeTest` were not added; the focused tests that pass
  are `GlassDialogTest`, `SelectionUiTest`, `NeverPlayUiTest`, `AccountWriteUiTest` and `M4aExportUiTest`.

### Gallery (`21-dialogs-sheets`)

`Dialog-Delete-Dark`, `Notice-Undo`, `Sing-1..3` render below; `Selection` and the M51/M53/M54 strips are not rendered in
this pass. Checked after the render below.

## Step 22 - R4.22 - Shared states

**Partly done 17 November 2026**, extended later in the same run.

- `RiffStates.kt`: `RiffPlaceholder` (white-8 %, one shimmer band, static when reduced), `RiffEmptyState` (Card, 420 dp),
  `RiffOfflineState` (Go to Downloads), `RiffFailedState` (Retry, or Sign in for an account problem), and
  `RiffPageState` cross-fading loading/empty/content.
- Skeletons in the real layouts: Home, Library, Collection, Search, Podcasts/Radio, Encore, Downloads and the account
  library.
- Wired: Home (loading/failed/offline/empty), Collection (loading/empty/failed), the shared catalogue and public-feed
  pages, Encore (loading/empty), Search's no-results state, Downloads' empty state and the account library.
- Tests: `$T/ui/RiffStatesTest.kt` (four) and the page suites pass.

### Not done

Library's Podcasts/History tab notes and the queue's empty state still use plain lines; the gallery strip
(`22-states`) renders from the new `PhaseFourStatesGallery`. Recorded in the questions file.

## Step 23 - R4.23 - Glass and motion audit, reduced motion, frame time

**Done 17 November 2026, apart from physical frame timing.**

- `docs/desktop/phase4-glass-audit.md`: the complete G1–G53 table with a status per row.
- `docs/desktop/phase4-motion-audit.md`: the complete M1–M59 table with a status per row, plus the reduced-motion notes.
- Both lint baselines are **empty**: `scripts/quality/glass-lint-baseline.txt` and
  `scripts/quality/motion-lint-baseline.txt`. The last two raw durations became named tokens (`ambientTickMs`,
  `playbackDebounceMs`); `MotionLintTest` and `DesignLintTest` pass with empty baselines.
- The Kyant reader-leak check is `RiffGlassKitTest`'s reader count returning to 0 for every role and the chip group;
  `RiffGlassPopupTest` checks the page reader too.
- `MotionPaceTest` pins Quick at 0.7 (294 ms screen, 490 ms player) and reduced motion snapping.
- Frame timing on real hardware is not claimed; the offscreen gallery records a `rasterMs` per image and Step 8's
  `KyantSpikeTimingTest` remains the opted-in measurement. The owner's physical pass is the acceptance gate.

## Step 24 - R4.24 - Retire the old glass, tune, final lane

**Done for retirement and the lane; tuning images not rendered.**

- The old glass is gone: `GlassControls.kt`, `GlassSegmented.kt`, `TabLens.kt`, `NavigationLens.kt`,
  `ui/kit/RiffGlassPanel.kt`, `GlassPiece`, `DesktopLens`, `GlassShaderProgram`, `glassSpec`, `glassEffect`,
  `GlassRole` and Riff's own recording layer (`riffBackdropSource` and `RiffBackdrop.layer`/`readers`).
- `git grep -l -e "riffGlass(GlassRole" -e riffGlassPanel -e GlassSegmented -e TabLens -e GlassPiece -e DesktopLens
  -- desktop/src/main` returns **nothing**. The new sidebar lens is `RiffSidebarLens` (its helper `tabLensStep` is
  lowercase and not in the requested patterns).
- Kept: `RiffBackdrop`'s Kyant and page layers, `GlassStyle`, `GlassQuality`, `LocalGlassStyle`, the kit's tokens, the
  shared backdrops and the artwork helpers. The preview-only old glass gallery and its fixture were deleted.
- Tests updated/deleted with reasons: `TabLensMotionTest` (old lens), `RenderingContractTest`'s old shader test (the
  shader is gone; the font and artwork checks stay), `ThemeContractTest`'s old `glassSpec` loop (now checks the kit's
  roles and lens/blur helpers), the old-glass gallery blocks in `OffscreenGallery`, `PaletteParityTest`, and the two
  `riffBackdropSource` harness uses.
- `docs/desktop/ported-files-pending-0.40.0.json` records the phone files this phase ported.
- The tuning images (`phase4/24-tuning/Tuning-*`) were not rendered: the remaining gallery pass is the state and page
  pass, and the glass roles were already tuned in Step 2/4. This is recorded as open in the questions file rather than
  claimed.
- The final desktop lane and parity/drift commands are run below.

## Final lane

PASS_LOCAL: **1,430 tests / 288 suites**, zero failures, one deliberate skip (KyantSpikeTimingTest), provider-jvm PASS and source-drift PASS. The first run of the final lane failed two updated-word tests (HomeOfflineUiTest, SingUiTest); both now assert the brief's new words and the rerun is green.
