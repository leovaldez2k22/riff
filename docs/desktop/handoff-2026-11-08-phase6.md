# Desktop Phase 6 handoff — 8 November 2026

The owner asked: **“stop at the next best possible opportunity and write a handoff.”** Implementation has stopped. Do not resume automatically from this document; wait for the owner to resume work. Only the already-running offscreen verification is being allowed to finish before this handoff is finalized.

## Worktree and preservation rules

- Work only in `C:\Volume D\Riff\.claude\worktrees\desktop`, branch `desktop/foundation`.
- HEAD is **46c28b4**, the completed Phase 5 source checkpoint. **Phase 6 is not committed.** Its source/tests/docs are staged for review; no push/publication occurred.
- The main checkout `C:\Volume D\Riff` belongs to unrelated Android work. Do not edit it, run its lanes for this task, or stop its builds. At the stop request, unrelated Gradle PID **21472** was still running Android assemble/unit tasks; the exact standalone restriction is in `artifacts/desktop/phase6/standalone-eligibility.json`.
- `PLAN.md` has two owners’ changes: this task’s staged evidence is **20 additions / one deletion**; the unrelated Phase 12 work remains **198 additions / one deletion unstaged**. **Never run `git add PLAN.md` wholesale.** Clean copies are `artifacts/desktop/phase6/PLAN-base.md` (HEAD) and `PLAN-own.md` (only this task’s additions). The index was built from PLAN-own using exact UTF-8/LF bytes with `git hash-object --stdin` and `git update-index --cacheinfo`.
- Do not stage or overwrite the four unrelated local handoffs: `handoff-2026-11-07-night.md`, `handoff-2026-11-08.md`, `handoff-task-2.12-2026-11-07.md`, `handover-desktop-phase1.md` under `docs/desktop`.
- This new handoff is separate from those files. It is intentionally left as a local handoff, outside the existing staged implementation checkpoint.
- Any later local commit needs `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Do not infer permission to push, publish or write to a real account.

## Owner decisions and holds

The owner explicitly approved both decisions in this chat:

1. **D9:** exclude Cast, voice search and video from the first desktop release. Seven Android file rows and the Cast feature are owner exceptions. The dated correction in Phase 3 status supersedes its old Cast carryover row.
2. **Mood photographs:** desktop may send mood search words and a Riff/version user agent to Openverse/Wikimedia Commons and fetch returned licensed images under Android’s allowlist: `api.openverse.org`, `commons.wikimedia.org`, `*.staticflickr.com`, `upload.wikimedia.org`, `thumb.wikimedia.org`, `images.unsplash.com`. Attribution/source/license stay with the image. No account/library data is sent.

These approvals do **not** lift the screen/interactive or Native/audio holds. No visible app, file chooser, CUA session or audible/native playback acceptance was launched. Offscreen ImageComposeScene rendering is permitted. Do not run `nativeBackgroundTest`, `episodeSpeedAcceptance`, `downloadPlaybackAcceptance`, loopback, physical input, Snap/monitor or listening/soak acceptance until the relevant hold is explicitly lifted. Long lanes/timing acceptances need the machine alone. No Android PR lane was run; the phase-level full PR gate remains open.

## Where the implementation stands

Read [Phase 6 status](phase-6-status.md), [unfinished acceptance](unfinished-acceptance.md), [the parity register](parity-register.md), and Phase 6 in PLAN before resuming. **Do not call Phase 6 complete or fully accepted.** Components and source adaptation are narrower than phase acceptance.

The staged work includes:

- Removed `WorkspaceStages.kt`; separate screens and shared kit. Home, Library, Search, player, Settings, Encore/public feeds/support have narrower DTO/command/data boundaries. Package names deliberately remain `com.musicglass.desktop`; package moves belong to Task 10.6.
- Android occurrence-safe QueueOrder: shuffle once, reshuffle/restore, insertion after current and earlier user additions; bulk selected additions use one patch.
- Real anonymous Home shelves/See-all/continuation/raw cache; persisted moods and 27 speed-dial pins; bounded daily licensed photos with atomic immutable image/attribution commit and last-success fallback.
- Responsive player, size-keyed artwork decode, Android marquee guards, menu/Back, previous/next deck clicks/drag/wheel with occurrence/revision fences and reduced-motion behavior.
- SQLite TrackSort and full identity order; 128-row metadata pages, eight-page UI cache, responsive sortable table, whole-selection actions with the explicit 5,000 queue limit. Separate production 100k timing acceptance exists.
- Adaptive lazy grid rows and immersive local collections; provider artwork/subtitle/shelves retained through navigation, actual named album/See-all navigation. Large playlists offer “Play loaded page” when Play All would exceed the supported queue.
- Title-bar Ctrl+K/search navigation and arrow/Enter suggestions; Android best-song merge; bounded per-account submitted history and clear action.
- Actual Android radio channels/categories and podcast sources, public-feed cache/fencing; automatic tail append through PatchQueue with Android recording deduplication. Live single-item radio needed the Android next-page/related/artist-search ladder, now implemented and covered by a sanitized recorded response.
- Downloads route/progress/actions/offline badges and atomic per-job folder index; old jobs retain old directories, retries preserve legacy locations and removed jobs do not exhaust a lifetime index budget.
- Encore name merging throughout counts/tops/ranks/discovery/history; bounded sequential signed-out artist photos and top-song fallback. A real content-addressed artwork key is distinguished from an HTTPS photo URL. Invalid/failed channel lookup falls back to name search.
- Responsive real Settings sections and shortcuts. All 18 durable preference fields are covered.
- Occurrence-exact local playlist sort/remove/delete/move Undo, five-second playlist offer, actual overlay above the dock and polite live-region announcement. No account-write feature was added.
- QueryDiagnostics screen, recursive diagnostics-only path/address/credential redaction, bundled CHANGELOG What’s New.
- Styling budget is now `{}`. All old literals were moved into theme roles without changing their values; no new library dependency was added.
- Complete inventory of 240 Android files plus numbered features 1–35: 130 adapted, four ported, eleven platform-only, seven owner exceptions and **88 unfinished file rows**, plus **ten unfinished feature rows**. Coverage passes; default full-parity gate deliberately fails until the unfinished rows close before Phase 11.

## Verified receipts

All paths below are relative to the desktop worktree. Artifacts are ignored/local, not distribution resources.

- **`artifacts/desktop/phase6/accepted-components-3.log`: PASS.** Twelve desktop suites / **44 tests**, zero failures. Covers queue, Home/cache/pins/photos, player actual offscreen drags and high-resolution cache isolation, title-bar keyboard, bounded 100k-identity library rendering/revision reload, fake-provider non-interrupting radio patch, all settings fields/restart, public cache/category fencing, navigation and zero style allowances.
- **Production data: four suites / 13 tests PASS.** `LibraryPagingTest`, `PlaylistUndoTest`, `EncoreArtistMergeTest`, `EncoreIntegrationTest`; retained under `desktop-data/build/test-results/test`. See `gallery-live.log` / `final-verification.log` for the filtered data tasks. No target was relaxed.
- The desktop lane’s own Python suite passed **14 tests** after recording the new standalone table timing exclusion in `scripts/quality/verify.py`.
- `final-verification-3.log`: focused checks PASS and actual anonymous network probes completed. Latest `live-catalog/receipt.json`: search **18 songs**, expected Kendrick Lamar/SZA recording first; radio **six shelves / 69 live items**; recommendation recovery **20 new candidates**; licensed mood JPEG credited to **w_lemay**, **CC BY-SA 2.0**, source attribution retained.
- **Home and Music Podcasts were refused by YouTube Music for this network’s country.** Public podcast video search remains reachable. These are explicit external limitations, not passing Music feed journeys. No fixture replaces that missing live evidence.
- `final-package.log` and `package-audit.json`: distributable built/audited, no app launch. Main JAR SHA-256 **c59ef152d02c283a9e59fb9e7f0da3d3513c3559ebe490633f0b89b3a46edfd5**; Windows bridge **9b47efe62b8902921ba018c3ee87d0d98bb99284a88919bd8f56b48e3822b8ad**, byte-equal to the built DLL. Exact changelog/notices/licenses/provenance and launcher are present; test/gallery/probe classes and recorded fixtures are excluded.
- Final gallery status is recorded in the finalization section below. Output: `artifacts/desktop/gallery/phase6-accepted-final`; log: `artifacts/desktop/phase6/final-gallery.log`. The wrapper enforces unchanged source fingerprint, every image hash/dimension, complete route/size/density coverage and zero native windows.

### Retained failures and their fixes

- `support-tests.log` accidentally ran desktop’s broad unit suite because its Gradle filter attached only to the last task: **433 tests, one failure**, the old SettingsStore assertion expecting 15 fields instead of 18. Fixed; 18-field tests now pass. It ran under competing load, so it is not timing evidence.
- `final-verification.log` / `final-verification-2.log` exposed sidebar first-layout scrolling re-entering offscreen measurement and cancelling the clock collector. Seeding LazyListState’s initial index fixes the cause. The test closes every rendered image and still asserts exactly 100 dock-only updates, with no shell/stage/sidebar/inspector recomposition. `final-verification-3.log` and final focused checks pass.
- Intermediate/superseded galleries were cancelled when new code corrections made their source fingerprint obsolete. Do not use them as final-source evidence. The extraction comparison remains valid only for its original mechanical extraction: 69 exact PNGs, 18 greeting-time differences and five caret differences, no geometry change found.

## What remains for the next resumed session

1. Review the final gallery pixels, especially compact/sidebar layouts and the player/collections with inspector closed. Passing coverage is not a visual review. Existing gallery routes use deterministic fixture data and do not prove every loaded/error/offline/dialog state. More populated table/Encore/photo variants may be needed.
2. Audit strict Task 6.1 slicing: album/artist/playlist stages and reusable collection helpers still use LocalDesktopCatalog/LocalDesktopHost adapters; they were not all converted to pure DTO-only presentations. Do not overstate this as a completed architectural audit.
3. Audit Task 6.8 collection inventory: grids render the current DesktopCatalog projection, which still originates from the legacy paged library slice. The new Songs table covers the full store, but that does not prove exhaustive album/artist discovery over all 100k tracks.
4. Run `:desktop-data:libraryTableLoadAcceptance` and `:desktop-data:encoreLoadAcceptance` **alone**, against unchanged 100 ms/page and 300 ms Encore targets. They are explicitly excluded from normal unit tests and listed in the quality lane’s exclusion ledger.
5. Run `python scripts/quality/verify.py --lane desktop --offline` when no competing build is present. The final full desktop lane has not run. Do not describe focused checks or the old 432/433 broad run as this final gate.
6. Obtain actual permitted provider evidence for Home/moods/podcast feeds when the provider is available in the network’s country. HomeParity uses real-shaped synthetic data; the recorded fixture added here is the actual one-item radio response, not a successful Home response. Real artist-photo acquisition is also not proven by the licensed mood-photo probe.
7. Keep held Native episode/download playback, actual chooser/export/Back/Snap/input/monitor journeys and prior endurance/listening obligations open. Full repository PR and default zero-unfinished parity gates remain open. Follow the detailed status ledger rather than ticking all 17 subphases.
8. Review the staged diff before making a local checkpoint commit. Preserve unrelated PLAN work and handoffs. The owner’s stop request means no further implementation/acceptance should start until resumed.

## Build environment for resume

PowerShell, explicit desktop workdir, UTF-8 Python (`python -X utf8 -`). Sandbox is read-only; writes/builds/git needed approved `require_escalated` execution. No auto-review rejection occurred.

```powershell
$env:JAVA_HOME='C:\Volume D\Riff\.toolchain\jdk-21.0.12.1+1'
$env:GRADLE_USER_HOME='C:\Volume D\Riff\.toolchain\gradle-user-home'
$env:ANDROID_HOME='C:\Volume D\Riff\.toolchain\sdk'
$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
$env:GRADLE_OPTS='-Dorg.gradle.project.kotlin.compiler.execution.strategy=in-process'
```

Use `-PriffDesktop=true '-Pkotlin.compiler.execution.strategy=in-process' --offline --console=plain`. Gradle `--tests` applies to its task: put desktop filters immediately after `:desktop:test`, then data filters immediately after `:desktop-data:test`. Never assume a filter at the end limits every earlier test task.

## Stop finalization

The already-running operation ended successfully before yielding control: **104 PNGs**, validated hashes/dimensions/coverage, **zero native windows**, unchanged source SHA-256 **ca91b8e6bbaf0f3e2661bb1189be7168118e271c51ca4f4d6cbc68e8125f27a8**. Receipt: `artifacts/desktop/gallery/phase6-accepted-final/verification.json`; log: `artifacts/desktop/phase6/final-gallery.log`. Raster median 358.59 ms / p95 1037.70 ms were measured under competing build load and are not displayed-frame or performance acceptance. Final pixel review is still open.

No desktop build/test/gallery process remains from this task. The unrelated main-checkout Android build was left untouched. No new implementation/acceptance started after the stop request, no Phase 6 commit was made, and this handoff is untracked/local. Staged source/docs plus the separately preserved unrelated PLAN changes are the resume point.
