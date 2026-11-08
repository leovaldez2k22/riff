# Desktop handoff — 9 November 2026

Stopped at the owner’s requested quota boundary: the live read-only tool reported 90% used / 10% remaining in the 300-minute primary window. No reset was used. All owned Gradle/gallery/package jobs had completed before this handoff; the unrelated Android release build remains untouched.

## Scope and working tree

Resume only in `C:\Volume D\Riff\.claude\worktrees\desktop`, branch `desktop/foundation`. The main checkout `C:\Volume D\Riff` contains unrelated Android 0.30.0 / Riff+ release work. Do not edit it, run Android tasks for this desktop request, or stop its processes.

The owner asked for continuous work until only 10% of the five-hour quota remains, then a handoff. A read-only quota tool is available: find `mcp__codex_app__get_usage_limits` in ALL_TOOLS. The stopping threshold is primary.usedPercent >= 90, not 30 elapsed minutes. No quota reset was redeemed. Do not automatically resume after a reset; wait for the owner’s next instruction.

Local commits in this run:

- `9a51397`: Phase 6 screens, parity inventory, real feeds/downloads/Encore/settings, full-store collections and their corrections; 136 files.
- `4f05f93`: protocol 2.12, atomic transition controls, persistence, late vocal hints, safe idle diagnostics and Phase 7 ledger.
- `273a86d`: reusable mixer timeline pool, zero-allocation component checks and the offscreen UI-thread recovery.

No push, publication, account write, visible app launch, Native playback, loopback or owner listening check occurred. Final documentation/audit/handoff changes follow those production commits. Read git status before editing: unrelated Phase 12 PLAN changes remain unstaged. Never stage PLAN.md wholesale. Older untracked handoffs were preserved.

## Decisions and holds that still apply

- D9: Cast, voice search and video are excluded from the first desktop release. Do not reopen this decision.
- Mood photographs: Openverse/Wikimedia metadata lookup and Android’s returned-image host allowlist are approved. Mood words and a Riff/version UA only; retain source, author and license with the image.
- LRCLIB/lrc.red title, artist, album and duration lookup is already approved. New destinations and real-account writes retain their plan gates.
- Screen/interactive hold: no visible app/window activation, CUA, actual chooser, physical keys, Snap/monitor or displayed-performance acceptance until the owner explicitly starts screen tests. Windowless ImageComposeScene images are permitted.
- Native/audio hold: do not run the held Native/background, episode/download playback, loopback, device switching, listening or endurance journeys. Existing recorded/corpus/listening conditions remain required; memory-output tests do not replace them.
- Timing benchmarks and the full desktop lane need the machine alone. Android release builds were active throughout; they were not interrupted. The full repository PR lane also remains open. Do not call a phase accepted from these focused checks.

## What changed in Phase 6

The earlier handoff’s two source gaps are fixed. Albums/Artists now query every local collection identity from SQLite and decode only 64-card pages, with eight cached pages. Artist album shelves use the same source. A production host test opens album/artist 799 from an 800-collection store while that track is absent from the legacy 500-track projection. Headers come from actual collection rows. Album/artist/playlist details and download rows now take explicit state/commands.

Metadata revisions change only after committed track/album/artist writes; history/privacy writes and rollback/savepoint failures do not invalidate these page sources. Songs rows share in-flight 128-row requests. Compact collection artwork is bounded beside the title and controls. Production-data tests cover inventory/scope/order, metadata invalidation, paging, migration/history, duplicate playlist undo and Encore.

Phase 6 remains unaccepted: Music Home and Podcasts were country-refused on this network in the real 8 November probe. Successful search/radio/continuation and a real licensed mood JPEG are recorded separately. Fixture galleries do not replace those failed live journeys or the missing Encore artist-photo/live acceptance.

## What changed in Phase 7

Tasks 7.1–7.3 have source and component coverage. SetBlend carries mode, length and enabled state atomically, so selecting an Android-style mode enables it with one command and no LoadQueue. Protocol 2.12 rejects older workers. Slow analysis-owner setup runs on a bounded serialized worker configuration executor, outside the IPC reader. SettingsStore now has 20 tested fields; old files retain Crossfade and the old two-second default. Late loaded lyrics resend the current pair’s vocal hints with PrepareSources, without reopening the queue. Started plans retain their immutable timing.

Settings → Playback exposes Crossfade, Smart and Automix (beta), with Android’s 1–12 second plain length range. Smart/Automix hide that slider and explain variable timing. Pointer/accessibility checks and six compact/wide renders pass. A real idle worker test selects Automix and verifies diagnostics while native audio is unloaded and there are zero sinks. The native backend is no longer initialized merely to read idle diagnostics; unavailable process-handle telemetry is null.

Task 7.5 is partially complete. MixerSpanRing preallocates 32,768 slots, enough for the actual 350 ms headroom plus one block even with one-frame reads. Pruning on each append prevents old spans accumulating behind fast memory outputs. Unpresented spans are never silently overwritten. Clock/queue/rate regressions pass. Warmed allocation counters report zero bytes for 10,000 blocks each of span retention, plain rendering and Smart rendering. This is not the required full recorded-mixer JFR audit.

## Verification receipts

Local receipts are in `artifacts/desktop/phase6-resume` and `artifacts/desktop/phase7`.

- Phase 6 resumed components: 17 desktop suites / 51 tests and 12 data suites / 49 tests, all passing. Further focused download/rendered-row checks passed.
- `configuration-tests.log` / `.json`: seven suites / 41 tests pass, including a real idle subprocess, protocol bounds, settings restart, queue preservation, late hints and actual offscreen control actions.
- `span-ring-tests.log` / `.json`: seven suites / 52 engine/clock/patch/rate/configuration/ring tests pass.
- `component-allocations.json`: spanRingBytes=0, plainRenderBytes=0, smartRenderBytes=0 after warmup; one allocation-counter test passes.
- `broad-non-timing-unit-fixed.log` / `.json`: 84 suites / 456 tests, zero failures, zero skipped; verifyProviderJvm passes. A local untracked init script excludes LargeLibraryBenchmarkTest while Android builds run. Normal Native/recorded/codec exclusions and normal lane membership are unchanged. This is not the full desktop lane.
- `final-gallery.log`: 140 PNGs, exact coverage/hashes/dimensions, zero windows, stable desktop/src SHA `b71fd63221e1729296bb4364b4646c6e2122d8bfec71274088f2b5231f736337`. Output: `artifacts/desktop/gallery/phase7-thread-confined`. Raster timings under load are not displayed-performance evidence.
- `package.log` / `package-audit.json`: distribution rebuilt and statically audited without launch. Main JAR SHA `32b03e09c5195d5aa9f5188508c66ab36058bb9207f18448cbbaaa68cee113a6`; Windows bridge SHA `9b47efe62b8902921ba018c3ee87d0d98bb99284a88919bd8f56b48e3822b8ad`, exactly matching the built bridge. Current transition classes and protocol 2.12, notices/changelog/licenses/launcher and test exclusion pass.

Retained failures: the first broad run had 456 cases / one failure, a Compose RectList exception during CollectionGridTest disposal. Unconfined IO continuations could race render/disposal. The asynchronous grid/table tests and gallery now run composition, semantics, render and close on one owned UI thread, suspending polling to let IO return there. Assertions and deadlines were retained. The corrected broad run and full fresh gallery pass. Earlier partial/cancelled galleries are superseded, not acceptance evidence.

## Next work, in order

1. Continue Phase 7. Task 7.4 is not implemented: separate presented entry from engine-primary/audible entries, switch UI/lyrics at incoming presentation, preserve both positions for mid-blend restore and credit each occurrence/cycle once. Read PLAN Risk 2 and the Automix report first. Do not just replace currentEntryId with secondaryEntryId: HostContext anchor handling, QueueView planning, PlaybackClock, next/previous actions, session checkpoints and DesktopLibraryController history currently share the primary identity. Keep engine ownership distinct from UI presentation and test patch/removal/seek/repeat/restore during blends.
2. Finish 7.5 with the real recorded-mixer JFR audit when permitted. Component zero-byte counters do not prove the whole mixer path. Diagnose 7.6 against plain loopback on the same endpoint; keep correlation threshold 0.65. Tasks 7.7 recorded Android-reference comparison and owner listening remain open.
3. Implement 7.8 completely, not just a detector. The source audit read Android SilenceWatch and Feature 9/log: both acquired-tail analysis (last audible block plus margin, minimum saved time) and guarded 50 ms RMS fallback are needed. Preserve seek-into-silence, repeat-one, last-item, episode/live/classical, active-blend and sleep guards. No silence setting is exposed yet.
4. Implement 7.9 endpoint selection (null follows Windows default; exclusive off) and retain the real device-switch owner check. Implement 7.10’s quality/cache/metered/original-audio behavior. WindowsNetworkCost already exists, but DesktopProvider still asks for AudioQuality.AUTO. Quality belongs in resolution/cache identity and worker configuration, not merely Settings. OriginalAudioPolicy’s source-language/non-DRC filtering still needs the actual SDK integration.
5. When there is no competing build, run unchanged standalone data targets: libraryTableLoadAcceptance (100k pages <=100 ms), encoreLoadAcceptance (100k occurrences <=300 ms), the normal LargeLibraryBenchmarkTest/FTS targets and the full desktop lane. Do not lower thresholds or stop Android builds to manufacture an idle machine.

Remaining entire-plan work: Phase 2 cold remote seek and exit/endurance; Phase 4 physical SMTC/media keys/Explorer/tray/window/power acceptance; Phase 5 actual caption/Snap/monitor/input acceptance; Phase 6 region-allowed provider journeys and held Native/screen/timing/full-lane gates; the Phase 7 work above; Phase 8 lyrics follow/source ladder/rendering/accuracy/romanization; Phase 9 account/login/read-only integration, separately gated account writes and data policy; Phase 10 source sharing/drift/dependency/build work (respect D10 and Android’s active split); Phase 11 installer/activation/updater/accessibility/performance/soak/clean-machine/signing/publication. Unrelated Phase 12 adds the 0.30.0/Riff+ follow-up after Android prerequisites. Its PLAN text is uncommitted owner work. The parity register still has 98 unfinished rows; coverage-only passes, full zero-unfinished parity must close before Phase 11 acceptance.

## Resume commands and staging

Set JAVA_HOME to `C:\Volume D\Riff\.toolchain\jdk-21.0.12.1+1`, GRADLE_USER_HOME to `C:\Volume D\Riff\.toolchain\gradle-user-home`, and ANDROID_HOME/ANDROID_SDK_ROOT to `C:\Volume D\Riff\.toolchain\sdk`. Use desktop Gradle tasks with `-PriffDesktop=true -Pkotlin.compiler.execution.strategy=in-process --offline --console=plain`. Filters apply to the immediately preceding task. Use explicit workdir and Python `-X utf8` for file edits.

Read `docs/desktop/phase-6-status.md`, `phase-7-status.md`, `unfinished-acceptance.md`, `parity-register.md` and PLAN.md. Regenerate images only after desktop/src is stable. The reusable package check is `python -X utf8 scripts/desktop/audit-package.py --report artifacts/desktop/phase7/package-audit.json`.

For partial PLAN staging, `artifacts/desktop/phase6/PLAN-own.md` holds only this work’s version. Edit the same owned section in it and the working PLAN, then git hash-object its normalized LF contents and update-index --cacheinfo the resulting blob for PLAN.md. Verify the unrelated Phase 12 working diff survives. Never add PLAN.md wholesale or any older untracked handoff. Local commits use the project’s Co-Authored-By footer. Publication, pushes and account writes are not authorized by implementation continuity.
