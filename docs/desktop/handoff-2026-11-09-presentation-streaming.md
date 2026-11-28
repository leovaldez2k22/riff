# Desktop quota handoff — 9 November 2026

Implementation stopped after the latest five-hour quota read reported **93% used / 7% remaining**. The owner requested a stop at 10% remaining; the last check crossed that threshold. Do not resume implementation without the next explicit continuation. No reset credit was redeemed.

## Workspace and source

Use `C:\Volume D\Riff\.claude\worktrees\desktop`, branch `desktop/foundation`. Production HEAD before this documentation commit is `03a4d92`. Do not work in the parent Android checkout or stop its processes. No push, publication or account write was performed.

New local commits:

- `d573267`: Phase 7.4 hardware presentation, public host/clock/transport/lyrics projection, single-credit SQLite history and schema-4 mid-blend restore, including repeat-one and incoming position zero. Protocol 2.13.
- `f744210`: guarded acquired-file and live Float RMS end-silence detection, durable off-by-default setting, plain-fade timing, diagnostics and component tests. Protocol 2.14.
- `ebc3f14`: immutable acquired header/tail reader across an uncached middle, with no fetch/zero-fill on holes and independent lifetime.
- `03a4d92`: real-provider streaming quality/Data saver/High downloads, live pinned-cache budget and quality/representation identity, Android original/non-DRC HTTP response filtering, 100–300% boost and legacy gain migration. Protocol 2.15; 26 durable settings.

The status ledger describes implementation choices and limits: [Phase 7 status](phase-7-status.md). Phase 7 is **not accepted end-to-end**.

## Verified receipts

- Presentation focused: nine suites / 48 cases, zero failures/skips. `artifacts/desktop/phase7-presentation/repeated-deck-tests-fixed.log` and `.json`.
- Full desktop lane at the earlier `d573267` source: **101 suites / 526 cases**, compile/unit/provider PASS. `phase7-presentation/full-desktop-lane/lane-summary.md` and `desktop-unit.json`. Do not extend this receipt to later source.
- End-silence focused: 11 suites / 65 cases; broader final 45-second implementation: 92 suites / 497 cases; cached partial-tail/transport/memory mixer: eight suites / 44 cases. Receipts under `artifacts/desktop/phase7-silence/`.
- Streaming/sound focused: ten suites / 51 cases. Actual provider-selection seam, real HTTP client pipeline with fixture transport, cache pin/eviction, DSP, settings/restart, pointer interactions and actual idle worker. `phase7-streaming/final-policy-tests.log` and `.json`.
- Final production source broad regression: **97 suites / 517 cases**, zero failures/skips, provider JVM PASS. `phase7-streaming/broad-unit.log` and `.json`. Normal Native/recorded/codec exclusions plus the local LargeLibraryBenchmark exclusion apply. It is not the full desktop/PR lane.
- Warmed meter plus 5,000-entry queue eligibility and the prior ring/plain/Smart component counters allocate zero bytes. Full mixer JFR remains open.

All PCM verification above used explicit generated decoder doubles and memory outputs. No native audio endpoint, audible playback or AWT window was opened. Inspected control images: `phase7-silence/settings-on.png` and `phase7-streaming/settings.png`.

## Final checks still running when the handoff was written

Do not launch duplicates before inspecting process state and logs.

1. Unified exec session **17683** runs the final orchestration. Its initial metadata probe failed on a truncated ten-character test ID; it then renders the 140-image gallery, builds `:desktop:createDistributable` and runs `scripts/desktop/audit-package.py`. At the last observation the gallery had reached Radio. Logs: `phase7-streaming/final-gallery.log`, `package.log`, `package-audit.log`; results: `gallery/phase7-streaming/verification.json`, `phase7-streaming/package-audit.json`, `final-check-status.json`. That last status's `live` value belongs to the first invalid-ID attempt.
2. Session **62763** reruns the corrected metadata-only probe with the actual eleven-character `dQw4w9WgXcQ`. Read `phase7-streaming/live-probe-fixed.log` and `live/report.json`. The existing report at handoff creation still described the invalid-ID attempt. The corrected run had started but had not emitted a quality result. Do not call it successful or region-blocked from the old report. No media capture/decoder/output is requested.
3. Session **9309** is an artifact-only Java diagnostic helper for the first invalid-ID exception. It is unnecessary after identifying the typo; it does not edit production source. `phase7-streaming/diagnosis.log`.

Source stayed fixed during gallery rendering. The reusable package audit now checks protocol 2.15, current presentation/silence/streaming classes, exact Windows bridge bytes, notices/licenses/provenance and exclusion of all added test/probe harnesses. Until the new audit finishes, the old protocol-2.12 distribution/audit is historical.

## Remaining plan

First finish collecting the running checks above and document any failure honestly. Then check whether the machine is alone before timing/full-lane work; no competing Android process may be stopped to manufacture that condition.

Phase 7 still needs: recorded presentation/history verification; full mixer JFR; plain-versus-blend loopback diagnosis at the unchanged 0.65 threshold; recorded Automix/owner listening; real recorded/container/index tests for both silence paths; **Task 7.9 endpoint selection implementation and physical switching**; final current-source full desktop/PR and actual streaming/audio acceptance. Persistent SABR reuse, smart-download membership and later storage work are not claimed by the new direct verified-cache controls. Optional all-silence trimming is not implemented.

- Phase 8: Lyrics
- Phase 9: Account and data
- Phase 10: Stop the drift
- Phase 11: Release
- Phase 12: Android 0.30.0 features

Earlier carryover stays open: Phase 2 cold-seek measurements and long reliability/exit acceptance; Phase 4 physical Windows media/tray/power checks; Phase 5 visible Snap/titlebar/scaling/monitor checks; standalone production 100k Library/Encore tests. The parity register deliberately retains its open rows; component implementation is not full release parity. See [unfinished acceptance](unfinished-acceptance.md).

A useful Phase 8.1 audit finding, **no source change made**: desktop LyricsView still forces LoadLyrics on opening, treats any pointer press as user scrolling, and runs its frame loop while paused. Actual Android `LyricsPanel.kt:61–108` uses drag-only follow suspension, explicit manual Resume follow, tap-to-seek restoring follow, cached observation and a playing/timed/lifecycle-gated frame loop. It has no automatic idle-resume timer, contrary to the plan's assumption. Resolve that source/plan discrepancy when implementing 8.1; do not invent an Android timeout.

## Restrictions and repository hygiene

Screen/interactive work requires the owner's explicit instruction to start screen tests. Native/audio/recorded/device/listening/endurance holds remain. Full PR is required before declaring a stage done. Publication, pushes and real-account writes retain their gates. D9 excludes Cast, voice search and video from the first release. Approved mood/lyrics network destinations remain as recorded; no new destination was added here.

`PLAN.md` still has unrelated Phase 12 edits: approximately **198 additions / one deletion** after owned commits. Preserve them. Owned clean plan is `artifacts/desktop/phase6/PLAN-own.md`; stage its LF-normalized blob with `git hash-object`/`update-index`, never stage the entire working PLAN. Five older untracked handoff files remain untouched. The artifacts directory is ignored; logs, helper init scripts, receipts and package output are local.

Build environment: `.toolchain/jdk-21.0.12.1+1`, `.toolchain/gradle-user-home`, `.toolchain/sdk` under the parent Riff root. Use `-PriffDesktop=true -Pkotlin.compiler.execution.strategy=in-process --offline --console=plain`. Do not run Android tasks for this desktop request. The local non-timing init script is `artifacts/desktop/phase7/non-timing-unit.init.gradle`; it does not change normal lane membership. New local commits carry the required co-author footer.
