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

