# Never play — R2.13 / PLAN 12.7

12 November 2026. Step 7 implements local per-account rules, including guest. No account feedback write, native output or visible-window acceptance is claimed.

## Contract and desktop adaptation

- Stable video IDs and UC channel IDs only; names are display metadata and never a match key. Missing artist IDs do not block namesakes. Live/local-song menu exclusions follow Android. Known provider artist/live facts survive a cache refresh that lacks them.
- Migration `9.sqm` advances SQLite schema 9 to 10, retaining earlier data. `never_play(scope,kind,id,name,added_at)` has a composite primary key. Durable repository transactions keep at most 1,000 rules per owner in append order. A direct add refreshes its occurrence and retains the latest 1,000; additive import and selection preserve existing rules and report capacity instead of evicting them. Names are bounded to 180 characters.
- The visible queue keeps its occurrence IDs and ordering. A pure immutable planner projection omits blocked entries from the worker queue, including initial preparation, patches and on-demand source windows. Policy reads host-owned snapshots; it never accesses mixer-thread state. Fifty consecutive blocked upcoming entries form a stop barrier. At that boundary, playback pauses with a reason. An entirely blocked queue cannot spin.
- Explicit song/queue picks and the chosen occurrence when starting a collection play once. The override is cleared after leaving it; blocked repeat-one and repeat-all cannot replay it indefinitely. With rules active, repeat-all wrap is bounded in the host so it cannot reintroduce a blocked occurrence through the worker’s repeat path. Without rules, existing queue/repeat behavior is preserved.
- Next/Previous use the same bounded rules. Blocking the presented song or artist skips now, including a presented incoming occurrence; no available next pauses with a reason. Undo removes the rule without starting music. Real blend/output timing remains the held Native check.
- Account-token guards reject stale menu/selection writes. Account changes load that owner’s SQLite list and reapply policy; radio results are filtered against the current rules when appended. No names, IDs or rule changes are sent to a service.
- Song/card/player menus offer Never play / Play again for the song and a known artist. Selection offers Never play and Ctrl+Shift+B, preserving tap order and reporting duplicates, unsupported items, existing entries and the 1,000-rule ceiling. Settings → Library → Not interested shows only the active owner, with Undo on each row.
- Schema-1 backup import/export carries `never_play` key/artist/name/time for guest and represented Android owners. Import is additive/idempotent, keeps isolated account scopes, clamps times as Android does and reports capacity. Export discovers owners with only never-play data and counts unmapped native-owner rules as skipped. Hidden items and phone playlists remain deferred; the owner’s hidden-item decision is unchanged.

## Source and plan correction

Android `NeverPlay.kt` at `60786c935060f8bc491a386bd250d20e6275f2fc`, its tests at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`, `QueueCoordinator.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d` and `LocalDataTransfer.kt` at `60786c935060f8bc491a386bd250d20e6275f2fc` supply the reference rules. The watch map records the adapted files.

The brief quotes the 8 November local-only implementation log. Android’s later 9 November song menu also calls `neverPlayEverywhere` to send YouTube feedback; artists remain local-only there. The owner’s hard no-account-write instruction and existing Step 20 / D8 gate take precedence. PLAN 12.7 now states that distinction. Only `NeverPlay.kt` is closed as a desktop adaptation; `NotInterested.kt` remains unfinished account work. No Android source, runtime library, network host or native mixer code changed.

## Verification

- Focused regression: **21 suites / 147 tests, zero failures/skips**, `artifacts/desktop/r2-13-focused-final-facts.json` and `r2-13-focused-final-facts.log`. Covers the modified schema/migration fixtures, Android backup import/export, all new policy cases, existing queue/radio/presentation/player/popup/design checks and actual headless UI controls.
- Final ownership/constructor checks: **3 suites / 18 tests pass**, `artifacts/desktop/r2-13-focused-ownership.log`, after placing the repeat-policy field before constructor initialization. Includes all nine NeverPlayTest cases, two UI cases and seven unchanged presentation/restore cases.
- Full offscreen gallery: **198 PNGs, zero windows**, `artifacts/desktop/gallery/r2-13/manifest.json` and `artifacts/desktop/r2-13-gallery.log`. New empty/populated Settings views, add/undo menu states, and selection bar at compact/wide sizes are included. Compact Settings and selection images were inspected. Reproduce the new states alone using `:desktop:renderGallery --args="../artifacts/desktop/gallery/r2-13-never-play never-play" --offline` after the brief’s environment setup.
- Register coverage: **290 Android files, zero missing rows, 106 unfinished source/feature rows**. Watch map: **149 pairs**, with only the two pre-existing ArtworkMath source warnings; `artifacts/desktop/r2-13-drift.json`.
- **Desktop lane: PASS_LOCAL**; compile, unit and provider-jvm pass. **132 suites / 713 tests, zero failures/skips**. Receipts: `artifacts/quality/lanes/r2-13-desktop/lane-summary.json` and `desktop-unit.json`; log `artifacts/desktop/r2-13-lane.log`. No known flake was accepted. Excluded corpus/timing/native tasks retain their separate gates.

All six Android test cases are ported across data/host/UI tests. Additional checks cover bounds, stable append order, restart/migration/backup isolation, source-fact retention, worker projection, actual automatic boundaries through a short memory decoder, repeat-one/all termination, stale account commands, batch counts, and actual offscreen Settings Undo / selection actions.

Early failures were fixed, not accepted as flakes: append order initially used timestamps; two new host fixtures used provider IDs unknown to the default test decoder, corrected by an explicit injected memory decoder; three existing presentation/restore tests caught an extra startup LoadQueue, corrected to preserve the original single load. Each failure was reproduced alone. No assertion or admission bound was relaxed. Initial compile referenced the menu helper before its edit batch was complete; subsequent full compilation passes.

## Owner acceptance and limits

**Native/listening held:** blocked next during a blend, skip-now during presented overlap, real repeat/direct-once output behavior. Memory tests do not close that gate. `nativeAudioTest`, `nativeBackgroundTest` and audio-endpoint acceptance were not run.

**Owner screen check:** menus/labels, selection counts and capacity notices, Settings list/Undo, DPI/large text and account list switching when the account UI exists. No window was opened. R2.7 implements D8’s enumerated like/add/confirmed-copy brief; account NotInterested feedback/dislike/Undo remains the named 9.5 follow-up. no new decision is required for the local implementation. No later feature step was started.
