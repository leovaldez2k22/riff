# Desktop night report, 23 November 2026

Run by Claude under the owner's executive control (granted 01:05 until 08:00), alongside phone night
(`artifacts/device/night-2026-11-22`). Plan: [night-plan-2026-11-23.md](night-plan-2026-11-23.md). Base `88b3416a`.

## Start

- Started 01:10 (+05:30).
- Baseline: `parity-register.py --coverage-only` reports 43 unfinished rows (290 Android files, none missing). `drift-report.py`: 0 drifted of 363 watched pairs.
- Phone night's Gradle-heavy `kyant-bench` runs 02:25–03:20; heavy desktop builds stay out of that window.

## Stages

| Stage | Commit | Result |
| --- | --- | --- |
| 0 Preflight | (this commit) | Baselines recorded |
| 2A Collection header count and length | 528802e1 | `CollectionSummaryTest` 5/5 and `CollectionPageTest` pass; ProviderCatalog adapted; 42 unfinished rows |
| 3A Native launch resolver | (this commit) | `launch_plan_test.exe` built with Zig 0.15.2, all cases pass including a real `mklink /J` junction; `activation_pointer_test.exe` unchanged |
| 2C Sign-in Q18-013 guard | (this commit) | `AccountScreenTest` 12/12 incl. 2 new; changing account no longer finishes silently on a cached Google session, and auto-finish now needs YouTube Music's home path as on Android. **Unverified on a real account.** Saved-account multi-profile UI (Q18-087, Q18-110) left as an owner decision |
| 1 Register audit (groups A–D) | (this commit) | Read-only agent audit plus Android source checks: 7 rows adapted (AppearancePage, PlayerStatsLine, PlusStatsUi, LocalDataModel, LocalDataTransfer, Strings, MainActivity), 2 not applicable (PlayerMorphController, RiffWidgets). CatalogIndex stays to do pending an owner question |
| Audit gap 1: provider timeouts | (this commit) | Real bug fixed: hung search, catalog, library and cover requests no longer leave their screen loading for good (`ProviderDeadlineTest` 3/3, feed, catalog and library suites pass). Cancellation row adapted |
| 2B Stream lookup hints | (this commit) | `StreamHintsTest` 4/4, `StreamingPolicyTest` and `StreamLookupDeadlineTest` pass. Premium per account (774/141), no HLS, signed-out VISIONOS_SABR excluded. **Unverified on a real account**; SABR/bounded-range narrowing and a prewarm left to the owner (unfinished-acceptance.md) |
| 3B Named-pipe health channel | (this commit) | `HealthPipeTest` 5/5 on a real local pipe with a child JVM (handshake, wrong nonce, bad storage, wrong peer, timeout, exit; nonce absent from argv and output), `InstallHelperTest` 18/18 incl. new HEALTH_STORAGE rollback. Off by default |
| 3C Update wiring and disk-full | (this commit) | `DesktopUpdatePipeline` off by default (`DesktopUpdatePipelineTest` 3/3: no request while off), disk-full test added (`UpdateTransportTest` 9/9), `DesktopUpdateClientTest` 18/18, WiX fixture inspection rerun matches the recorded report. `packageRiffMsi` and `InstallerAssociationTest` run in Stage 4 |
| Audit gap 3: prepared player cache | (this commit) | Ported and attached; `PreprocessedPlayerCacheTest` 3/3; row adapted; drift report 0 of 364 |
| Audit gap 7: history retention | not changed | **Owner question, possible privacy gap.** Desktop keeps privacy per scope, but Settings, Clear history and backup import write only `local` and `guest` (`DesktopLibraryController.setHistoryPrivacy`, `clearHistory`, `DesktopBackupImport`). Plays of signed-in YouTube Music songs are recorded under `account_…` scopes, which keep the defaults (save on, 90 days) and are never pruned. So "Save listening history" off and Clear history appear not to reach account plays (read from code, not reproduced on a real account). Android applies one setting to every owner and prunes all daily. Pruning account scopes now would delete under a default the owner never chose, so nothing was changed. Proposed fix for the owner to approve: apply the chosen privacy to every scope with history, then prune all scopes at most daily |
| Audit gap 8: heading semantics | (this commit) | Page, section and shelf titles are screen-reader headings on all nine main pages (`AccessibilityAuditTest` 3/3, keyboard and design lint pass); no visual change |
| Audit gap 4: radio limits | (this commit) | Automatic recommendations now 6 per round up to 80 entries, as Android (was 25 up to 5,000); queue suites pass. Seed model (tail seed vs Android fixed seed with continuation) left as an owner question |
| Audit gap 9: build identity line | deferred | Needs configuration-time git and source hashing in `desktop/build.gradle.kts` and changes packaged resources; not worth the risk the night before the packaging audit. Proposed for a day session |
| Audit gap 2: podcast genres | (this commit) | Each podcast chip but For you searches that genre, keyed per genre and owner; an account change reloads the chosen chip (`SignedInFeedTest` 10/10). Live results unverified |
| NVDA journey (Task 11.6) | not run | Portable NVDA 2026.3.1 (from nvaccess.org, Authenticode signer NV Access Limited, valid) was made under `.toolchain/nvda-portable` with a silent-voice config; nothing was installed. A fresh app image ran on a throwaway data folder. The computer-use request to drive the Riff window was refused, so no keyboard journey was taken and nothing got round the refusal. Unattended, NVDA announced only "Riff" and then "unknown": nothing has focus at start, matching the M1 log (`artifacts/desktop/nvda-night-2026-11-23/nvda.log`, local only). The owner's journey stays open; both processes were stopped |
| Stage 5A: sheet and notice suites | (this commit) | New `SheetsTest` 3/3: every Sleep timer preset, song counts, Queue end, fade kept on a running timer and chosen beforehand, Turn off, and the speed sheet's five presets and pitch section. New `NoticeTimingTest` 4/4 in real time: 4 s alone, 6 s with Undo, pointer pauses and leaving restarts the 4 s, a newer notice replaces the text politely and gets its own time. The M4A warning gate and Sing panel states are already covered by `M4aExportTest` and `SingUiTest`, so nothing new was needed there |
| Stage 5B: shared empty states | (this commit) | The empty queue's plain muted line is now the shared `RiffEmptyState` ("Nothing up next", with Show history opening the panel's History). `RiffEmptyState` takes a null button for states with nothing to offer. Library Podcasts and History already used it. `RiffStatesTest` 6/6, queue drag 1/1. Gallery render deferred until after the 02:25–03:20 window. **Visual change for the owner to approve on screen** |
