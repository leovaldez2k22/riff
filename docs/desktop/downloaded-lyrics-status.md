# R2.31 — downloaded lyrics and cache lifecycle

15 November 2026. PLAN 8.8; owner requested this named R2.10 follow-up. No numbered brief exists after Step 28. **Done headlessly.** Implementation is headless; owner screen/listening/device/account acceptance remains deferred until after Phase 3 implementation/headless completion. This task does not start Phase 3.

## Behavior and Android source corrections

Downloaded words are independent assets, bound to a scoped Complete download receipt and its exact audio SHA-256. Playback, phrase search and optional M4A export can read them after disposable-cache eviction and reopening offline. A removed or changed receipt cannot expose/write the old asset; audio leases are acquired through DesktopDownloads' integrity-checked exportSource and released on completion/cancellation/removal/shutdown. Preferences survive asset removal and cache expiry, without moving a fetch timestamp.

Existing local TTML/LRC/TXT sidecars keep their precedence. Downloaded lyrics precede even forced network lookups, matching Android; downloaded word-timed/instrumental documents are retained without another lookup when forced, including unchecked guest-version words after their marker expires (Android sets versionUnsure only when not forced). A saved line document is displayed immediately, then a higher-quality cached/fetched answer or checked guest-version answer can replace it and become the durable copy. A failed upgrade retains the saved fallback. Explicit source previews remain transient (R2.14) and cannot overwrite automatic/download documents; stale preference dialogs are rejected against the selected content ID.

Android's network cache expires after seven days, including word/instrumental answers. Desktop now follows this for every non-local network row. Expiry is enforced when reading disposable documents and when promoting them at a new download completion, rather than a background timer; it does not expire downloaded assets. Existing complete associations are intentionally preserved by migration before trimming. Word/guest verification waits twelve hours after a completed search. Desktop persists useful interim line answers before cancellation, unlike Android's final cache-file write: a separate completed-search marker prevents cancellation from pretending verification finished. User preference writes and marker updates preserve the original fetch age.

After public-download completion, one library-owned worker obtains missing lyric assets (at most 50 seconds per lookup); startup scans also recover missing assets, skipping saved assets before acquiring/hashing audio again. The verified audio is already Complete and remains usable if lyric lookup fails. Missing assets can retry after restarting the asset owner. Conflated completion signals never block the next audio transfer. The callback target is volatile and a post-publication wake covers resumed completion between the initial scan and host assignment. Private/incomplete/live/episode rows are excluded; no account client is used. The worker closes before the shared lyric transport, downloads and database.

Read Android baselines:

| Source | Commit read | Desktop adaptation |
| --- | --- | --- |
| LyricsRepository.kt | e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d | Offline-first cache upgrade/expiry, hierarchy-v4 metadata identity, retry/miss bounds and separate completion markers |
| OfflineDownloadEngine.kt | 50bfa42f20e0fc4ff582d24e32cb927859393aa5 | Existing verified-audio callback wakes owned, bounded asset work; no Android service/Context |
| OfflineMusicStore.kt | aaaf00d2df6b0377269f6af7a00ff312677cd687 | SQLite receipt/SHA-bound payload with transactional promotion/removal instead of a sibling lyrics.json |

Android source/tests were read; app/ is unchanged. Existing eight-source rank/version/transport rules and R2.14 translation/source choice remain intact. The source code, not an inferred 5,000-row equivalence, defines the port.

## Bounds and schema compatibility

- Disposable cache: 80 rows **per scope**, at most **2 MiB UTF-8 JSON payload per row**, newest fetch time retained with deterministic track-ID ties. Logical maximum 160 MiB per scope excludes SQLite indexes/pages/WAL; it is not a physical file-size promise. This explicitly replaces desktop's former 5,000-row cap. Android has 80 JSON files with a 1 MB read cap; the desktop envelope includes raw text and additional identity/preferences metadata, so these byte limits are an intentional adaptation, not equivalent policies.
- Retry markers: 80 per scope, metadata-specific, twelve-hour completed-check interval. Missing-answer memory: 100 recording keys, five minutes; metadata/account changes do not reuse another recording's cooldown. Existing R2.14 eight-song transient choice memory remains; no duplicate 32-document Android object cache is needed over bounded SQLite and the presentation owner.
- Durable assets: separate from disposable rows, same 2 MiB payload cap, one per complete receipt. Existing production public-download queue is capped at 1,000; lyric storage is additional to the audio-only quota. Removing a download cascades the asset; independent scoped timing/romanisation preferences remain. This is not a new account-backup record type.
- Schema 16 / migration 15.sqm adds downloaded_lyrics, lyrics_preferences, lyrics_retry and a cache age index. Migration promotes existing scoped Complete download associations **before** cache trimming, retaining v1 documents and timing/romanisation; malformed legacy preferences get neutral/clamped defaults. Legacy rows had no recording key, so migration preserves their existing scoped association rather than claiming retroactive provenance. New v2 rows carry hierarchy-v4 metadata identity. Unsupported future payloads are rejected at decoding; a future database version is refused by the existing migration guard.
- Fresh databases, legacy migration chain, rollback injection/retry, expiry/reopen, byte bounds, scope isolation, changed SHA, stale writes, cached upgrades and preference preservation have focused tests. Old downgrade fixtures now strip schema-16 objects and expect version 16; production migration does not mask errors with IF NOT EXISTS.

## Verification

Receipts: ignored artifacts/desktop/r2-31/.

- Final focused command: offline :desktop-data:test plus :desktop:test --tests '*Lyrics*Test' --tests '*M4aExport*Test' --tests '*ActorNonBlockingTest' (bundled JDK 21, in-process Kotlin). **259 tests / 45 suites PASS: desktop 147/20; data 112/25; zero failures/errors/skips.** final-handoff-focused.log, final-handoff-counts.json and final-handoff-xml/ retain the receipts. This includes the 16 new desktop lifecycle, seven worker and six data lifecycle cases; existing ladder/version/translation/source choice/tools/search and export cases still pass.
- Earlier focused corrected regression: 90 tests / 12 suites pass; broader lyrics/data run: 240 / 41 pass. These overlap the final 259 and are not added to it.
- Parity coverage: **290 Android files, zero missing rows, 70 unfinished** (LyricsRepository now adapted). Source drift: **362 watched pairs**, only the two pre-existing ArtworkMath/DesignTokens and ArtworkMath/RiffApp advisories; unrelated baselines unchanged.
- **Final desktop lane PASS_LOCAL: 1,179 tests / 232 suites, zero failures/skips; compile, unit and provider-jvm PASS.** Run desktop-20261114T210000Z, after the final startup-publication correction; desktop-lane-handoff-final.log and final-desktop-lane/ retain exact receipts. The pre-handoff lane also passed 1,179/232. Only the two unchanged source-drift advisories remain; no current-run flake or waived failure. Source and owner holds are unchanged.

Earlier attempts are retained, not flake waivers: a legacy downgrade fixture left new tables behind (fixed fixture and isolated rerun passed); compilation caught a ConcurrentHashMap API and a test media-ID typo; the existing cancellation test failed in the broad run and alone, exposing an interim-write/completed-marker bug (fixed without changing the assertion). A new scope-isolation fixture first used an inaccessible internal SQL method, then addressed the database directory as a file; it now uses direct JDBC against the fixture's actual library.sqlite, and passes alone. The first full desktop lane completed **1,176 tests / 232 suites: 1,175 pass, one failure, zero skips** (compile/provider-jvm pass). ActorNonBlockingTest.productionCodeDoesNotUseRunBlocking reproduced alone (one test, one failure): the new shutdown join used a coroutine bridge outside the production allowlist. Replaced it with bounded job-completion signaling, matching the existing synchronous export-owner shutdown pattern; the guard and its allowlist remain unchanged. Phrase search now requires the durable SHA-matching copy, with a regression proving rejected metadata cannot leak through a disposable-cache fallback. A final source review also found that new download completion must not promote an already-expired network row into a durable asset; promotion now checks the same injected clock/lifetime and a focused test covers this boundary. The second lane (preceding the final promotion/force/startup corrections) completed 1,176 tests / 232 suites with one failure, zero skips: README-listed CollectionGridTest.largeCollectionInventoryDecodesOnlyVisiblePagesAndInvalidatesOnMetadataChange, IllegalArgumentException (LayoutNode not found in RectList). Its isolated rerun passed **one test, zero failures/skips**; collection-grid-alone.log and collection-grid-alone-xml/ preserve this accepted known flake. No assertion or UI code was changed for it.

No UI/rendering/native/audio code, dependency, model or network destination changes. Offscreen screenshots and codec/endpoint tasks are unnecessary for this storage step. nativeAudioTest, nativeBackgroundTest, endpoint acceptance and real-window/listening/account checks were deliberately not run.

## Owner work, after Phase 3

Inspect saved lyrics on a public download without first playing; reopen offline, clean disposable cache and confirm words/timing/phrase search remain. Inspect optional saved words in a tagged M4A export in the existing export acceptance session. These are deferred screen/file checks, not new product decisions or authorization to open a window now. All pre-existing R1.13/device/listening/account and phase-level PR/release gates remain open.

## Changed files

| File | Change |
| --- | --- |
| `PLAN.md` | Close Task 8.8 headlessly with shipped-source corrections and held acceptance. |
| `desktop-data/src/main/kotlin/com/musicglass/data/DownloadRepository.kt` | Promote fresh cached lyrics atomically only for a verified Complete audio receipt. |
| `desktop-data/src/main/kotlin/com/musicglass/data/DownloadedLyricsRepository.kt` | Keep phrase search on durable SHA-matching payloads after cache eviction. |
| `desktop-data/src/main/kotlin/com/musicglass/data/LyricsCacheRepository.kt` | Separate bounded network rows, durable assets, independent preferences and completed retry markers. |
| `desktop-data/src/main/kotlin/com/musicglass/data/SqliteLibraryRepository.kt` | Advance to schema 16 and invalidate lyric-search snapshots on durable writes. |
| `desktop-data/src/main/sqldelight/com/musicglass/data/Library.sq` | Declare downloaded lyrics, preferences, retry markers and age index. |
| `desktop-data/src/test/kotlin/com/musicglass/data/AccountPlaylistCopyTest.kt` | Expect schema 16 in the existing legacy migration regression; assertions and behavior remain intact. |
| `desktop-data/src/test/kotlin/com/musicglass/data/AndroidBackupImporterTest.kt` | Expect schema 16 in the existing legacy migration regression; assertions and behavior remain intact. |
| `desktop-data/src/test/kotlin/com/musicglass/data/DownloadRepositoryTest.kt` | Expect schema 16 in the existing legacy migration regression; assertions and behavior remain intact. |
| `desktop-data/src/test/kotlin/com/musicglass/data/HistoryAuthorityTest.kt` | Expect schema 16 in the existing legacy migration regression; assertions and behavior remain intact. |
| `desktop-data/src/test/kotlin/com/musicglass/data/NeverPlayRepositoryTest.kt` | Expect schema 16 in the existing legacy migration regression; assertions and behavior remain intact. |
| `desktop-data/src/test/kotlin/com/musicglass/data/PlaylistImportsTest.kt` | Expect schema 16 in the existing legacy migration regression; assertions and behavior remain intact. |
| `desktop-data/src/test/kotlin/com/musicglass/data/ProviderLibraryCacheTest.kt` | Expect schema 16 in the existing legacy migration regression; assertions and behavior remain intact. |
| `desktop-data/src/test/kotlin/com/musicglass/data/ScrobbleRepositoryTest.kt` | Expect schema 16 in the existing legacy migration regression; assertions and behavior remain intact. |
| `desktop-data/src/test/kotlin/com/musicglass/data/TransitionFactsMigrationTest.kt` | Expect schema 16 in the existing legacy migration regression; assertions and behavior remain intact. |
| `desktop-data/src/test/kotlin/com/musicglass/data/TransitionLegacyFixture.kt` | Strip schema-16 objects when constructing genuine older-schema fixtures. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopLyricsLookup.kt` | Retain offline-first force/upgrade behavior and bounded metadata-specific miss memory. |
| `desktop/src/main/kotlin/com/musicglass/desktop/SyncedLyricsRepository.kt` | Read durable fallbacks, expire network rows and preserve preferences through versioned upgrades. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt` | Wake asset work on verified completion and close it before transport/download/database owners. |
| `docs/README.md` | Record R2.31 follow-up/schema 16 or link the new lyrics status in the documentation index. |
| `docs/desktop/audio-lyrics-source-audit-2026-11-12.md` | Close the historical lyric/cache gap while retaining dated source-review history. |
| `docs/desktop/capability-matrix.md` | Record durable offline lyrics and distinguish held owner acceptance. |
| `docs/desktop/parity-register.md` | Close LyricsRepository as adapted and add download-store/engine evidence. |
| `docs/desktop/phase-8-status.md` | Record Task 8.8 completion and preserve screen/listening holds. |
| `docs/desktop/phase2-briefs/README.md` | Record R2.31 follow-up/schema 16 or link the new lyrics status in the documentation index. |
| `docs/desktop/ported-files.json` | Watch the exact Android commits reviewed for new and updated ports. |
| `docs/desktop/recovery-audit-2026-11-11.md` | Mark R2.31 done headlessly with a precise evidence link. |
| `docs/desktop/sbom.md` | Record reuse of existing dependencies/hosts and Android D14 lyric-asset trigger. |
| `docs/desktop/unfinished-acceptance.md` | Queue offline/cache/export owner checks after Phase 3. |
| `docs/privacy.md` | Disclose approved download/startup lookup triggers and exact local storage/retention limits. |
| `desktop-data/src/main/sqldelight/com/musicglass/data/15.sqm` | Preserve complete legacy associations/preferences before trimming the disposable cache. |
| `desktop-data/src/test/kotlin/com/musicglass/data/LyricsLifecycleRepositoryTest.kt` | Verify byte/count bounds, SHA/scope lifecycle, migration and rollback/retry. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DownloadedLyricsWork.kt` | Own serial bounded download-asset lookup, verified leases and cancellation. |
| `desktop/src/test/kotlin/com/musicglass/desktop/DownloadedLyricsWorkTest.kt` | Cover completion, failure/retry, serial work, removal, shutdown and scope exclusions. |
| `desktop/src/test/kotlin/com/musicglass/desktop/LyricsLifecycleTest.kt` | Cover offline reopen, expiry/upgrades, preferences, identity and stale receipt writes. |
| `docs/desktop/downloaded-lyrics-status.md` | Record full behavior, source baselines, bounds, migration, tests and this file ledger. |
