# Phase 4 motion audit

**Status 17 November 2026: partial.** This file records the motion checks made and what still needs the full row-by-row
pass from [Step 23](phase4-briefs/23-R4.23-audit.md).

## Verified

- `MotionPaceTest`: Quick (scale .7) makes `timed(screenMs)` 294 ms and the player opening 490 ms; reduced motion snaps
  instead of tweening.
- `DesignLintTest`/`MotionLintTest` pass at their current budgets. The strict empty-baseline pass was not done because
  legacy animations remain in files Step 24 would retire.
- New Phase 4 motion goes through `GlassMotion` and the Step 1 helpers (`riseIn`, `stagger`, `animateCountUp`,
  `motionRamp`) and is checked in the step strips: M35 Home/collection, M40 paging, M44 library sort, M39 Encore,
  M45 artist photo, M51/M54 not built, M52 search drop-down, M58 shimmer in the state kit.

## Not yet verified row by row

M1–M59 were not copied into a completed table with `file:line`, reduced-motion test and strip. A reduced-motion sweep
across every page and pop-up, the frame-time measurements, the Kyant reader-count leak test and the strict motion lint
baseline are still to do. Recorded as the Step 23 open work.
