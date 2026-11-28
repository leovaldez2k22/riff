# About this song — R2.24 / PLAN 12.18

12 November 2026. Step 8 ports Android's shipped song/artist background into the Background inspector. No later step is included.

## Contract and adaptations

MusicBrainz recording search matches the cleaned title and exact primary artist, rejects namesake artist IDs, chooses the earliest matching release and follows performance work relations for composers/lyricists/writers. A unique exact artist is the fallback when no recording matches. Wikidata sitelinks choose the preferred Wikipedia language then labelled English; disambiguation/missing articles remain absent. At most 1,500 excerpt characters are shown as literal plain text, with Wikipedia and MusicBrainz attribution/source links.

The inspector alone starts the lookup; leaving it cancels work. Retry is explicit. The song menu can inspect another song without changing playback/queue; inspecting the current song follows current-track changes. Changing account clears/restarts the displayed result. The host and cache hits construct no HTTP client. The public cache in desktop-data uses atomic writes, thirty-day expiry, 200 hashed files and 64 KiB per answer. Unavailable answers are not saved; backups exclude this cache.

The isolated client reuses JDK HTTP and BoundedMediaBody: exact HTTPS hosts/paths, no credentials/cookies, no redirects, 512 KiB replies and existing application User-Agent. MusicBrainz recording/work paths join artist paths; genres and background share a 1.1-second start gate and server Retry-After cooldown. Long cooldowns return unavailable rather than holding a panel request indefinitely. No host/library beyond Android feature 17 / D14 was added. No SQL migration, audio or Android source changes.

## Source and plan correction

Read Android SongBackground.kt, SongBackgroundDialog.kt and EncoreGenres.kt at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`; all six Android test cases are copied into desktop tests. PLAN's alternative `ui/shell/InspectorPane.kt` does not exist: the implemented path is `$D/InspectorPane.kt`. The brief describes a per-instance genre timer, but this checkout already shared it between genre-client instances through a companion object. R2.24 extracts that existing timer so background also uses it. Both adaptations are recorded in PLAN; the watched-port map records the source commits.

## Verification

- Focused checks: **8 suites / 27 tests pass, zero failures/errors/skips** (`artifacts/desktop/r2-24-focused.json` and `.log`). Android's six cases, exact destination guard, redirects/429/body bounds, shared genre/background gate/cooldown, cancellation, lazy/cache-hit behavior, cache expiry/size/eviction, menu/queue isolation and actual headless request/retry/link controls.
- Final regression checks: **4 suites / 15 tests pass, zero failures/errors/skips** (`artifacts/desktop/r2-24-regression-final.json` and `.log`). Six session-rate cases, two recomposition cases, four UI cases and three design-lint checks pass after the fixes below. Canonical spacing, scrolling and touch targets are retained. No known flake was accepted.
- Offscreen gallery: **14 PNGs, zero windows**, six states plus the actual inspector at 320×800 and 600×1000; `artifacts/desktop/gallery/r2-24-final/manifest.json`. Compact content and actual inspector images inspected, including selected-tab visibility, attribution/fallback and scrollable facts. Reproduce with `:desktop:renderGallery --args="../artifacts/desktop/gallery/r2-24-final background" --offline` after the brief's environment setup.
- Register coverage: **290 Android files, zero missing rows, 104 unfinished source/feature rows** after closing the two background files. Remaining rows belong to other tasks. The final watch map covers **155 file pairs**. The final watched-port report is `artifacts/desktop/r2-24-drift.json`; only the two pre-existing ArtworkMath warnings remain.
- **Desktop lane: PASS_LOCAL**, compile/unit/provider-jvm all pass. **136 suites / 730 tests, zero failures/skips**. Final receipts: `artifacts/quality/lanes/r2-24-desktop-verified/lane-summary.json`, `desktop-unit.json`; log `artifacts/desktop/r2-24-lane-verified.log`. Original failed receipts remain intact below. All background tests and all three repaired checks pass in the full lane. Excluded native/corpus/timing tasks retain their own gates.

## Failures investigated and fixed

The first full lane (`artifacts/quality/lanes/r2-24-desktop`, `artifacts/desktop/r2-24-lane.log`) compiled and passed provider-jvm, but failed two of 730 tests. These were not accepted as flakes:

- ShellRecompositionTest's focused-player/lyrics case reproduced alone. The new tab scrollbar's idle animation invalidated the inspector once. Moving the tab strip into its own restartable composable isolates that state; the same unchanged invariant passes alone and in the final focused regression. At compact widths the selected Background tab scrolls into view.
- SessionWriteRateTest's process-death case restored 24,661 ms while the later heard sample was 29,952 ms. It passed alone. Its accelerated player continues at 10× speed during SQLite open/read/deserialization, yet the assertion attributed all that elapsed read time to checkpoint staleness. The test now brackets the durable read: a saved position cannot be ahead of the heard sample after the read, or more than the unchanged 5,000 ms behind the sample before it. This preserves the five-second staleness bound at the read window without counting subsequent playback as lost data. No production session writer behavior or timing threshold changed. The corrected case passes alone, and all six session-rate cases pass together. Receipts: `r2-24-restore-alone.log`, `r2-24-recomposition-alone.log`, `r2-24-restore-fix-alone.log`, `r2-24-recomposition-fix-alone.log` and `r2-24-regression-final.log` in `artifacts/desktop/`.

The next full run (`artifacts/quality/lanes/r2-24-desktop-final`, `r2-24-lane-final.log`) passed both repaired checks, but StreamingSettingsTest failed during ImageComposeScene.close with `LayoutNode not found in RectList`. Its control/policy assertions had completed. This case passed alone (`r2-24-streaming-alone.log`); it was not treated as an accepted flake. The test now removes its lazy content and renders the disposal on the same UI dispatcher before closing the owner, retaining all assertions and propagating any disposal error. No production streaming setting changed. The lifecycle batch passes **4 suites / 14 tests, zero failures/errors/skips**: both streaming cases, both recomposition cases, all six session-rate cases and all four background UI cases (`artifacts/desktop/r2-24-lifecycle-final.json` and `.log`).

## Owner acceptance

Owner screen/browser checks are listed in [unfinished acceptance](unfinished-acceptance.md#r224--plan-1218--about-this-song). No window or real network/account operation is used in tests. No additional decision or listening check is needed for this feature; nativeAudioTest/nativeBackgroundTest/endpoint acceptance remain held.
