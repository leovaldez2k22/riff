# Phase 6 — screens and everyday parity

Work started 8 November 2026 in the desktop worktree, paused at the owner’s request, and resumed on 9 November. The earlier baseline and staged state are recorded in [the Phase 6 handoff](handoff-2026-11-08-phase6.md). **This phase is not yet accepted end-to-end.** Implementation, component verification and held acceptance are separate. Earlier gates remain in [unfinished acceptance](unfinished-acceptance.md).

## Owner decisions

- D9 resolved in this chat on 8 November: Cast, voice search and video are excluded from the first desktop release. The parity register records the seven relevant files as owner exceptions.
- Daily mood-photo lookup approved in this chat on 8 November: desktop may send mood words and a Riff/version user agent to `api.openverse.org` and `commons.wikimedia.org`, then fetch licensed images under Android’s host policy (`*.staticflickr.com`, `upload.wikimedia.org`, `thumb.wikimedia.org`, `images.unsplash.com`). No account credentials or library metadata are sent. Attribution, source and license stay paired with the image.
- Screen/interactive and Native/audio holds remain in force. No visible app launch, hardware journey or audible test is authorized by these two decisions. Publishing, pushes and real-account writes retain their own gates. The unrelated Android checkout/builds remain untouched.

## Implementation ledger

| Task | Implemented production behavior | Verification / remaining acceptance |
| --- | --- | --- |
| 6.1 | Removed WorkspaceStages; separate screen files, explicit Home/Library/Search/Player/Settings/Encore/public-feed/support state boundaries and command sinks. Album, artist and playlist details now also take explicit state/DTOs and command sinks; their presentation files do not read ambient host/catalog state. | Extraction lint/recomposition tests pass. Initial 92-image comparison: 69 exact matches; 18 Home clock-greeting differences and five Search caret differences. No geometry change was found. Final integrated gallery and full lane remain required. |
| 6.2 | Android queue ordering uses occurrence IDs: shuffle once, reshuffle, restore original order, insert after current and earlier user additions. Bulk selection appends through one queue patch. | Five QueueOrder cases pass, including host position/paused preservation and duplicate identities. Existing queue stress tests also passed in the broad unit run. |
| 6.3 | Anonymous provider Home shelves, real See all browse IDs/params, continuation, actual raw-response cache and offline banner/retry. Marketing content removed. | Home parser/cache tests pass. Live receipt confirms a country refusal for Music Home; a region/provider refusal is not a successful Home journey. Final gallery remains separate. |
| 6.4 | Persisted provider mood filters and up to 27 speed-dial pins, nine per page. Android licensed-photo rules, daily refresh, bounded decode/cache, immutable image/attribution commit and last-success fallback. | Pin/restart and photo commit-failure tests pass. New destinations are explicitly approved. Live photo receipt remains separate from fixture tests. |
| 6.5 | Responsive full player scales art with available height, size-keyed decode up to 2048 px, title-only marquee, real track menu, transport and Back. | High-resolution cache isolation/accessibility tests pass. Actual window/Back journey remains held; offscreen sizes are being verified. |
| 6.6 | Previous/next peeks, click, drag and horizontal wheel. Queue occurrence/revision fences prevent stale selections; reduced motion removes tilt/drag translation. | Actual offscreen drags pass in both motion modes. |
| 6.7 | SQLite enum-owned sorting for title/artist/album/duration/date added; full identity order with 128-row metadata pages, bounded eight-page UI cache, responsive columns and whole-selection context actions. Queue action limit remains honestly 5,000. | Paging/order tests pass; 100k-identity render test verifies bounded visible decoding and revision reload. Separate production 100k paging acceptance exists and must run alone against the unchanged 100 ms page target. |
| 6.8 | Virtual adaptive album/artist grid rows; responsive immersive local collections, working named album navigation; provider collection art/subtitle/shelf endpoints retained through navigation. | Navigation components and final gallery coverage pass. Grids still use the current catalog projection; exhaustive album/artist inventory beyond its legacy library slice needs review. Provider account-only collections remain unavailable until Phase 9. |
| 6.9 | Discover sidebar route, title-bar Ctrl+K focus, Up/Down/Enter suggestions, Android best-song-first merge, real card actions, scoped bounded submitted history and clear action. | Best-song policy and actual offscreen title-field keyboard tests pass. Existing partial-query privacy setting remains persisted. |
| 6.10 | Android’s curated radio handles/categories, bounded three-request channel lookup, live-only deduplication; Home podcast endpoint/shelves and Android podcast-search fallback. Cached public feeds and honest account-subscription message. | Public-feed full-cache/category-fencing cases pass. Latest live probe: six shelves / 69 radio items; Music Podcasts remains region-refused. Native episodeSpeedAcceptance is held. |
| 6.11 | Tail requests use actual provider seeds, account/queue fences, Android recording deduplication and a single append patch. Local/episode seeds and repeat modes do not start radio. | Fake-provider integration passes: current occurrence/play intent preserved, one initial load followed by PatchQueue. Live recovery now returns 20 actual candidates after Android’s next-page/related/artist-search ladder. A sanitized real single-item response is retained as a regression fixture. |
| 6.12 | Dedicated Downloads route, real progress/pause/resume/remove/Undo, actual offline badges and folder chooser. Atomic location index keeps old jobs in their original directory; new folder choice affects new jobs. Removed identities do not consume a lifetime location budget. | Folder/restart test passes; existing download integrity/resume tests remain relevant. Native downloadPlaybackAcceptance and visible chooser journey are held. |
| 6.13 | Encore artist names merge across ID/name credits in tops, counts, rank comparison, discovery and history. At most 20 sequential signed-out artist-photo lookups per page, separately cached, top-song cover fallback. | ABBA merge/history test and existing Encore integration tests pass. Production 100k Encore acceptance must run alone; visible stories/photos remain held. |
| 6.14 | Responsive Settings sections: appearance, sound, playback, privacy, desktop, shortcuts, about. Only existing host-backed controls are shown; changelog and diagnostics are reachable. | Every durable settings field is covered; round-trip test updated from 15 to 18 fields. Restart tests pass. Sleep/privacy/engine settings retain their existing component coverage and held Native acceptance. |
| 6.15 | Local playlist sort, move, remove and delete; Undo restores exact duplicate occurrence IDs/order and retains later additions. No account write path added. | Production SQLite duplicate sort/remove/delete/restore test passes. Shared notice/announcement refinements remain explicitly identified in the feature audit. |
| 6.16 | Diagnostics route uses QueryDiagnostics, shows actual worker fields and exports a recursively redacted diagnostics-only document. Windows/Unix/UNC paths, URLs and credential fields are stripped. What’s New reads build-bundled CHANGELOG.md. | Redaction test passes. Final package/resource audit and gallery remain required. Export file dialog/display journey is held. |
| 6.17 | Complete 240-file inventory and numbered feature audit through 35, including dropped 6/21/31 and D9 exceptions. All outstanding files map to a remaining phase. | Coverage-only gate passes: 88 unfinished file rows plus ten unfinished feature rows. Default full-parity gate intentionally fails until they close before Phase 11. This is not accepted full parity. |

## Verification receipts

Receipts are local under `artifacts/desktop/phase6`; test media and gallery fixtures are not distribution resources.

- `extraction-tests.log`: style and shell recomposition PASS.
- `queue-tests.log`: QueueOrder, SongActions and style PASS.
- `extraction-gallery-2.log` / `extraction-comparison.json`: 92 windowless images, comparison described above. These predate the actual Phase 6 screen redesigns.
- `home-tests.log`: Home/cache/pins/photos plus queue/style PASS.
- `player-feed-tests.log`: player drag/artwork/accessibility and style PASS.
- `support-tests.log`: the command’s filter applied only to the last Gradle task, so desktop ran the broad unit suite: 433 tests, one failure in the obsolete 15-field SettingsStore assertion. It ran under competing Android build load and is not a timing acceptance receipt. The assertion was fixed; no target was weakened.
- `focused-final-tests-2.log`: nine desktop suites / 29 tests PASS, no failures; verifies settings, feeds, queue, player, title-bar keyboard, library render, radio patch and zero style budget. Later compact-sidebar/cache refinements still require a final rerun.
- Production-data focused receipts currently cover four suites / 13 tests, zero failures (paging, duplicate undo and Encore).
- `gallery-live.log`: intermediate 104-image gallery PASS, but it predates the compact-sidebar/cache and final source fixes; it is superseded, not final evidence.
- `final-verification-3.log`: 43 focused desktop cases PASS after fixing sidebar first-layout re-entry; live recommendations then returned 20 candidates. The earlier two attempts exposed and retained the failing recomposition receipt. Seeding the lazy list’s initial position fixes the cancelled collector; the test still requires exactly 100 dock-only clock recompositions and closes every rendered image.
- `accepted-components-3.log`: 12 desktop suites / **44 tests PASS**, zero failures, including local-key Encore cover fallback. Production data remains four suites / **13 tests PASS**. The final subsequent source cleanup removes only a blank line at EOF.
- `package-audit.json`: rebuilt distribution passes notices/icon-license/provenance/launcher/current-native-bridge checks, contains the exact bundled changelog, and excludes test/gallery/probe classes and the recorded test fixture. No application was launched.
- `final-gallery.log` / `gallery/phase6-accepted-final/verification.json`: **104 images PASS**, hashes/dimensions/required coverage verified, zero windows, stable source SHA-256 `ca91b8e6bbaf0f3e2661bb1189be7168118e271c51ca4f4d6cbc68e8125f27a8`. Raster median 358.59 ms / p95 1037.70 ms under competing load are not displayed-performance acceptance. Final pixel review remains open.
- `standalone-eligibility.json`: the main checkout’s unrelated Android Gradle build was still active, so no standalone timing or full desktop-lane result is claimed.
- The desktop lane’s own Python verification suite passed **14 tests** after adding the standalone 100k table task to its explicit exclusions.

## Remaining gates

1. The 9 November implementation checkpoint has passed its settled-state gallery, representative pixel review and package audit (receipts below). Later source changes must retain equivalent coverage. These offscreen/package checks do not close visible-window acceptance.
2. Run the full desktop lane and production library/Encore timing acceptances with no competing build. Another session is repeatedly building Android in the main checkout; those processes must not be stopped or counted as desktop verification.
3. Resolve any actual public-provider/probe failure without substituting fixture success. Regional/provider limitations must be documented with the exact receipt.
4. Leave Native episode/download playback, actual screen/chooser/navigation, physical input, Snap/monitor and earlier endurance/listening gates open until the owner lifts their holds.
5. The full repository PR lane and default zero-unfinished parity gate are still open. Desktop component tests do not close either gate.

Unrelated Phase 12 PLAN edits and local handoff files are excluded from this work’s staging/commits.

## Live network result, 8 November

The latest `live-catalog/receipt.json` records actual anonymous requests: search returned 18 songs with the expected Kendrick Lamar/SZA recording first; radio returned six shelves/69 live items; recommendation recovery returned 20 new candidates; Openverse yielded a JPEG credited to w_lemay under CC BY-SA 2.0 with source/attribution retained. Home and Podcasts were explicitly refused by YouTube Music for this network’s country. Public podcast video search remains reachable, but it is not presented as a passing Music podcast feed. These are read-only network receipts, not episode playback or account acceptance.

The first integrated gallery was reviewed for compact navigation and player/collection layout. Subsequent superseded gallery attempts were cancelled when source corrections made their fingerprint obsolete. Only the final stable-source receipt may close the offscreen gallery check; raster timings under competing build load do not establish displayed performance.

## Collection corrections, 9 November

The resumed audit found that Albums/Artists still originated from the legacy 500-track projection. Production grids now obtain every local collection identity from indexed SQLite queries and decode only requested 64-card pages (eight cached pages). Artist album shelves use the same full-store source. Collection headers come directly from the selected album/artist record, so a collection beyond the current track slice opens with its actual title and tracks. Album/artist/playlist presentation stages receive explicit DTOs and commands. A request generation fences repeated visits to the same collection and offset.

A metadata-only revision signal invalidates Songs/Albums/Artists for committed track, album or artist writes, while history/privacy writes and transaction/savepoint rollbacks leave those page sources alone. A slow-page regression also exposed concurrent Songs rows requesting the same page; rows now share an in-flight request that survives individual row disposal. The compact album/artist layout puts bounded artwork beside the title and controls, correcting the oversized square artwork that previously pushed all metadata below the initial viewport.

Receipts under `artifacts/desktop/phase6-resume`:

- `collections-tests.log`: production-data inventory/revision and paging cases pass; initial desktop collection, navigation, style and recomposition checks pass.
- `collection-navigation-tests.log`: production host navigation opens album/artist 799 in an 800-collection database, while the target is absent from the legacy 500-track projection. Both authoritative headers and exact track identities pass.
- `collections-layout-tests.log` and `collections-final-tests.log`: six desktop suites / nine tests pass, including a 100k-identity grid, one-request slow metadata page, DTO boundaries, navigation, zero style budget and offscreen renderer dimensions. No native window or playback endpoint is opened.
- `gallery-states.log`: deliberately cancelled after pixel review found the compact header issue; it is not a final gallery receipt. The replacement adds 36 populated/loading/error/offline/mood presentation images to the existing 104-image route/size/density/quality matrix. These deterministic fixtures do not replace successful provider or audible acceptance.

The main checkout’s Android build remained active during these focused checks. No standalone timing or full desktop/PR acceptance is inferred from them.

The broader resumed component receipt, `accepted-components.log` / `accepted-components.json`, contains **17 desktop suites / 51 tests** and **12 production-data suites / 49 tests**, all passing. The data run deliberately leaves the timed FTS benchmark and the two standalone 100k acceptances out while the other checkout builds; their targets and normal lane membership are unchanged. `download-boundary-tests.log` passes after removing the download row’s ambient-host dependency.

Pixel review of the 140-image expanded gallery checked all five contact sheets plus full-size compact collection, populated table, Encore, Home error/offline/mood and download images. It caught an early capture of a partially recomposed grid even after the source callback returned. The renderer now waits for visible loaded-row semantics, and the slow-page grid/table tests require actual rendered titles with no remaining loading placeholders. A fresh stable-source receipt is required after that renderer correction. The mood image is a generated deterministic test pattern with fixture attribution, not the earlier live licensed-photo receipt.

Final checkpoint receipts for `9a51397`, 9 November:

- `settled-components.log`: seven desktop suites / 15 tests pass after the rendered-text assertions and download boundary correction.
- `gallery-settled.log` / `gallery/phase6-settled/verification.json`: **140 PNGs PASS**, zero windows, exact coverage/hashes/dimensions and unchanged source SHA-256 `bac6ac4819b98c423a6b9cf029d1e90488b57cfadc4d4d1fa1402e85abea9b75`. The previously partial 1280-wide album grid was inspected at full size and all visible rows are loaded. The other size/density/state variants retain the earlier contact-sheet and representative full-size review. Raster median 123.78 ms / p95 559.51 ms under competing build load are not displayed-performance acceptance.
- `package.log` / `package-audit.json`: rebuilt distribution passes changelog/notices/license/provenance/launcher checks, exact built Windows bridge match and expanded test-harness exclusion checks. Main JAR SHA-256 `7c6bf34e9997d340611208f96723d48b9c449afc6ecf57b00bbb65519133a364`; bridge SHA-256 `9b47efe62b8902921ba018c3ee87d0d98bb99284a88919bd8f56b48e3822b8ad`. No application was launched.

Phase 6 is still not accepted end-to-end: successful region-allowed Music Home/Podcasts journeys, standalone timings, full desktop/PR lanes and the held Native/screen/hardware/endurance checks remain open. The owner authorized continued work; independent Phase 7 implementation may proceed without treating these gates as closed.
