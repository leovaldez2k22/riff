# Phase 4 questions for the owner

The overnight run of 15–16 November 2026 builds Phase 4 while the owner sleeps. This file holds every decision the
briefs leave open and every place a brief said "stop and ask". Each entry says the step, the question, what I found, the
options and what I did meanwhile. Owner gate G1 after Step 10 and gate G2 after Step 24 are entries here too.

The morning report is written at the top of this file when the run ends.

## Owner gate G1 (after Step 10)

Not reached yet.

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

