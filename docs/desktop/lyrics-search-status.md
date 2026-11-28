# Search by lyrics — R2.16 / PLAN 12.5

12 November 2026. Step 10 only. Step 11 is not started.

## Contract and adaptations

Android LyricsSearch.kt and its four test cases are ported to SongItem. Folding uses NFKD, mark removal, NFKC, ROOT case and letter/number filtering. The minimum and script detector are unchanged: four folded UTF-16 characters, or two where Android's lyricNeedsRomanizing applies. One hit per song, a single-line hit before adjacent-line fallback, at most 50; original nonblank/non-gap text only. Translations and romanization are not searched. Production indexes at most 2,000 songs, matching Android; the explicit performance test uses 10,000.

The worker joins current-scope complete downloads to existing raw automatic lyric-cache rows, parses the already-held document without ICU enrichment, and keeps original lines/keys in memory. Partial, paused, failed, removing and cache-only tracks do not enter it. No sidecar scan, manual-source preview, file decode or provider lookup runs. This adapts Android's saved-download lyric files to desktop's current storage. R2.31 still owns durable downloaded-lyrics retention/cache expiry; absent or evicted words yield no hit and are not fetched by search.

A narrow committed revision covers metadata, saved lyric rows and complete-download membership, excluding ordinary transfer progress and listening-history writes. Rebuilds are serialized off the UI thread; rollback does not publish a revision. Scope/revision stamps, account-generation and search-generation guards reject stale results. Account changes clear query/results and invalidate the index. The library owns search/watch/account-invalidation IO jobs; its existing five-second shutdown budget cancels/joins them and attempts derived-term cleanup before closing SQLite. A timeout, like a crash, can leave derived terms until startup invalidation. The actor adds no synchronous coroutine join.

Search has a Lyrics chip, local hint/minimum/no-match states, actual song rows and original excerpts with matched spans highlighted. Cropped excerpts retain the match and UTF-16 boundaries. Desktop keeps its standard selection gutter, Enter/double-click activation and context actions. No provider cards/history/suggestions are presented in this mode. Submit, including URL-shaped text, stays local; enabling suggestions does not bypass the mode. Returning to Catalog clears the lyric phrase before online search can resume. Lyrics queries are never persisted as history.

## Why FTS is present

PLAN originally required a new table/migration without first measuring Android's memory approach. The Step 10 brief reverses that order. The required memory baseline was measured first, alone, using 10,000 invented songs / 320,000 lines (32 each), 32 warmups and 40 samples per query. Build 1,171.627 ms; medians/p95 in ms:

| Query | Memory median | Memory p95 |
|---|---:|---:|
| copper moon | 0.0448 | 0.0710 |
| moon we were | 0.1407 | 0.1843 |
| no such marble galaxy phrase | 40.2123 | 45.4436 |
| uniquebridgezz9999 | 45.4381 | 49.8053 |

The worst p95 misses 10 ms, permitting FTS candidates. Two positional encodings were tried: single-character terms (worst p95 372.4697 ms), then overlapping positional grams (48.4485 ms, also unnecessarily large). The chosen index stores distinct bigram/trigram terms per song with FTS5 detail=none. Generated ASCII terms and parameter binding prevent query syntax interpretation. Document-frequency hints are gathered during the build: up to four rarest trigram terms narrow longer phrases; bigrams admit two-character scripts. These hints select necessary terms only and never reject a candidate themselves, so stale/missing counts cannot create a false negative. Candidates may include out-of-order or three-line words; Android's exact matcher confirms each hit, preserving single-line priority, result order and the cap. Pagination continues past false-positive candidates. A repeat run also exposed per-query map/allocation spikes (50.9381 ms); caching the song map and identical excerpt spans reduced that to 10.2291 ms. The first rare-term implementation queried the FTS vocabulary per phrase and still reached 15.2208 ms in an isolated run. The final version gathers frequency hints during index construction, removing that query-time dictionary scan. No performance assertion or matcher semantics was weakened.

The derived table is initialized beside existing track_fts, so relational schema/user_version stays 10 and SQLDelight migrations remain 1–9. It contains recoverable local lyric information, not encryption; scope filtering and invalidation protect presentation. A crash may leave terms until startup invalidation. Portable export contains no derived table. No runtime library/host was added.

## Verification

- Final broad regression: **14 suites / 86 tests pass, zero failures/errors/skips**, covering all new search cases plus source-choice, production/load-policy, title-bar, actor/nonblocking-shutdown, design/selection and SQLite/download/migration regressions. Receipts: `artifacts/desktop/r2-16-regression-final.json` and `.log`. The 20-case final query/removal/scope batch also passed (`r2-16-final-query.json`).
- Quality lane exclusion-table tests: **16 pass, zero failures** (`r2-16-quality-tests.log`).
- Final gallery: **6 PNGs, zero windows**, results/minimum/no-match at 800×600 and 1280×800 (`artifacts/desktop/gallery/r2-16-final/manifest.json`). The results image was inspected; an initially unreadable selected-chip label now uses ink text. Headless controls cover entering/leaving Lyrics and actual row double-click command dispatch.
- Initial new host/UI fixtures failed twice: the short-query wait incorrectly required a job that should not exist, and the row fixture expected single-click play instead of desktop selection/double-click. A later fast run also exposed invalid zero-delay synthetic double clicks; it reproduced alone, and the fixture now supplies explicit 100 ms pointer timestamps. The short-query failure reproduced alone too; fixed cases pass with no accepted flake. One first test compile needed the three-argument fake LyricsLookup signature. Performance development failures are recorded above; memory pressure from a concurrent Android build made later timing runs ineligible as isolated receipts.
- Parity inventory: **290 Android files, zero missing rows, 103 unfinished parity rows**; LyricsSearch.kt is now adapted. Source watch map: **178 pairs**, only the two pre-existing ArtworkMath warnings (`artifacts/desktop/r2-16-drift.json`).
- Final isolated **10,000-song timing: 1 test passes**, worst p95 **1.6992 ms**, below the unchanged 10 ms limit. In-memory line/key build 962.1745 ms; FTS build including frequency hints 9,533.7795 ms. 32 warmups, then 40 samples/query; full candidate lookup, exact confirmation and original-text highlight mapping are timed. The concurrent Android build had exited before this run (`r2-16-timing-environment.txt`). Receipt: `artifacts/desktop/r2-16-timing-final.log` and `desktop/build/test-results/lyricsSearchTimingTest/`.

| Query | Final median ms | Final p95 ms |
|---|---:|---:|
| copper moon | 0.4262 | 1.4210 |
| moon we were | 1.4739 | 1.6992 |
| no such marble galaxy phrase | 0.2024 | 0.3456 |
| uniquebridgezz9999 | 0.6998 | 0.9448 |

The first desktop-lane attempt caught a real actor-contract regression: a new HostContext shutdown join used a forbidden blocking coroutine call. It reproduced alone. A thread dump also proved that join deadlocked with an inline executor's revision callback waiting for the host guard; the verified desktop test worker was terminated to finish the failed lane. That attempt reported **1 failure / 340 recorded tests**, with incomplete coverage, not acceptance (`artifacts/quality/lanes/r2-16-desktop/`, `r2-16-lane-thread-dump.txt`).

Search/watch/invalidation jobs now belong to the library's existing IO scope and existing bounded close path; the host adds no join. Revision watchers skip idle Catalog callbacks, and late results also check running state. The actor contract passes alone after the fix; a new lifecycle case proves cancellation finishes before invalidation while SQLite is still open. The whitelist is unchanged. All 86 focused regressions pass after this fix.

**Final desktop lane: PASS_LOCAL**, compile/unit/provider-jvm all pass: **144 suites / 775 tests, zero failures/skips**, with no lane flake. Receipts: `artifacts/quality/lanes/r2-16-desktop-final/lane-summary.json`, `desktop-unit.json`; log `artifacts/desktop/r2-16-lane-final.log`. Only the two pre-existing ArtworkMath source-drift advisories remain. No native/corpus/endpoint task was run by this step. The matcher register row is closed, PLAN 12.5 and recovery R2.16 are marked done; capability, privacy/SBOM, watched ports and owner holds are current. Step 11 remains unstarted.

 The timing task is deliberately excluded from ordinary test/lane load and listed with its reason in verify.py. Run `:desktop:lyricsSearchTimingTest --offline`; add `-PriffLyricsMemoryBaseline=true` to reproduce memory-only diagnostics (not a passing performance-budget assertion).

## Owner acceptance

See [unfinished acceptance](unfinished-acceptance.md#r216--plan-125--search-by-lyrics) for actual saved-download, keyboard/selection, DPI/large-text and owner-change screen checks. No new decision or listening check is required. Existing nativeAudioTest/nativeBackgroundTest/endpoint-opening acceptance remain held. This step opens no window, plays no sound, signs in nowhere and uses no credentials or account writes.
