# Phase 4 glass audit

**Status 17 November 2026: partial.** This file records what was checked and what still needs the full row-by-row pass
from [Step 23](phase4-briefs/23-R4.23-audit.md).

## What is verified

- The Step 2 glass kit is the single family used by new Phase 4 surfaces: `RiffGlassSurface`, `riffGlass(RiffGlassRole…)`,
  `RiffGlassPopup`, `RiffGlassMenuRow`, the liquid controls and the state kit.
- `DesignLintTest` passes with its current budget; the strict empty-baseline pass is **not** done because old glass is
  still used by pages not migrated in this run (Settings' inner `SettingsCard`s, some collection/encore panels).
- `RiffGlassTokens.kt` is the only place role constants live; no per-screen glass values were added.
- Faces (text/icons) are children above the glass in the surfaces built in Steps 11–22.

## Not yet verified row by row

G1–G53 were not copied into a completed table with `file:line`, role and per-quality gallery evidence. The following
surfaces remain on the old `riffGlassPanel`/`GlassRole` family and must be migrated before the strict lint and Step 24
retirement:

- `SettingsStage`'s `SettingsCard` and several inner panels.
- Remaining collection/encore/account/gallery panels that predate the Step 2 kit.

## Old-glass grep

`git grep "riffGlassPanel("` and `git grep "riffGlass(GlassRole"` still return production uses; none were removed in this
run because Step 24's retirement was not completed. This is recorded as an open question.
