# Documentation

Updated 29 December 2026. Latest published release: 0.50.1 (17 December 2026). 1.0.0 (Riff and Riff Lite, code 41, with Riff for Windows 0.51.0) is prepared as a draft on GitHub and becomes public when the owner publishes it. Anything not listed under "Current" is a historical record, kept as written and marked as such at its top.

## Current

For people using Riff:

- [Features and behavior](features.md)
- [Privacy and permissions](privacy.md)
- [Release notes for 1.0.0](release-notes-1.0.0.md), with [Riff for Windows 0.51.0](release-notes-0.51.0.md)
- [Release notes for 0.50.1](release-notes-0.50.1.md), [for 0.50.0](release-notes-0.50.0.md) and [for 0.45.0](release-notes-0.45.0.md) (published in December 2026)
- [Release notes for 0.40.0](release-notes-0.40.0.md) (published on GitHub, 28 November 2026), [for 0.30.0](release-notes-0.30.0.md) (published on GitHub, 9 November 2026), [for 0.21.0](release-notes-0.21.0.md) (published on GitHub, 6 November 2026), [for 0.20.0](release-notes-0.20.0.md) (published on GitHub, 31 October 2026), [for 0.10.0](release-notes-0.10.0.md) (published on GitHub, 24 October 2026) and the [changelog](../CHANGELOG.md)
- [Security policy](../SECURITY.md)

For people building or changing it:

- [README](../README.md): build, phones, check lanes
- [New commit ids since 29 December 2026](commit-ids-2026-12-29.md)
- [Contributing](../CONTRIBUTING.md), [release signing](release-signing.md), [0.20.0 handover](handover-0.20.0.md) (moved to another laptop on 30 October 2026; 0.20.0 was published on 31 October, and its laptop setup notes still apply)
- [Dependency license inventory](dependency-license-inventory.md) and its [CSV](dependency-license-audit.csv); [third-party notices](../NOTICE.md); [asset provenance](../licenses/placeholder-art.md)
- **1.0.0, the way to it:** [the last bug round and 1.0.0-rc1](rc1-1.0.0.md) (27 December, start here); [state of test build 19](watch-build-19.md) (26 December); [state of test build 18](watch-build-18.md) (26 December); [playlists from links and widget glass](playlists-and-widget-glass-1.0.md) (26 December, in build 19); [performance scan of Watch](performance-scan-watch-2026-12-26.md) (26 December, a record) and [what was fixed in Listen and Watch](performance-fixes-1.0.md) (26 December, in build 19); [state of test build 17](watch-build-17.md) (26 December); [state of test build 16](watch-build-16.md) (26 December); [state of test build 15](watch-build-15.md) (26 December); [state of test build 14](watch-build-14.md) (26 December, all 96 features); [state of test build 13](watch-fixes-test-13.md) (26 December, a record); [its handoff](handoff-test-build-13-2026-12-25.md) (25 December, a record); [handoff of test build 12](handoff-test-build-12-2026-12-25.md) (built since); [handover](handover-1.0-2026-12-23.md) (23 December, start here), [implementation plan](implementation-plan-1.0-2026-12-23.md) (23 December), the [approved Watch settings](watch-settings-1.0.md) and the [Riff island assessment](riff-island-assessment-2026-12-23.md) (set aside)
- **0.40.0, released 28 November** (Automix overhaul → cache reduction → Wi-Fi sync → misc fixes M1–M3 → startup speed → Android 11 support → Riff+ features, appearance, ringtone fix, auto-reopen and mobile-data loading):
  - [Automix audit and improvement plan](automix-audit-and-improvement-plan-2026-11-13.md) (13 November): closed for 0.40.0; 4.3 deferred, 4.4 accepted on 23 November. [Mixer design note](automix-mixer-design-note-2026-11-20.md) for 4.2
  - [Cache reduction plan](cache-reduction-plan-2026-11-13.md) (13 November): every stage committed and checked on the phone, 23 November (Stage 4's mobile-data cap reversed in Phase 1b, 24 November)
  - [Wi-Fi sync and remote control plan](wifi-sync-and-remote-plan-2026-11-14.md) (14 November): phone Phases 1 to 4 and the laptop side ship in 0.40.0, shown in every build; the 24 November live test stands for the cross-device checks (owner, 27 November). [Touch remote plan](touch-remote-plan-2026-11-23.md) (23 November): both directions built into the protocol, inactive
  - [Riff+ feature ideas: viability, work and size](riff-plus-feature-viability-2026-11-24.md) (24 November): eight surviving ideas plus appearance; all except plain-English lyric timing (#1) were approved and ship in 0.40.0
  - [Phone plan (moved into 0.40.0 except lyric timing)](phone-plan-after-0.40.0-2026-11-24.md) (24 November, updated 26 November): Phases S, 0, 1, 1b, 2, 3, 5, 6 and 7 (inactive) all ship in 0.40.0; only Phase 4 (plain-English lyric timing) stays out
  - [Implementation plan for 0.46.0](implementation-plan-0.46.0-2026-12-04.md) (4 December): order, steps and checks for every item, with the log of what is built
  - [Visual changes and bugs for 0.46.0](misc-fixes-0.46.0-2026-12-03.md): the owner's finalized list, with every design decision and prototype
  - [Misc fixes for 0.40.0](misc-fixes-0.40.0-2026-11-20.md): M1 to M3, closed and approved on 23 November; M3's source is the [mobile bug survey](quality/mobile-bug-survey-2026-11-20.md)
  - [Playback startup speed plan](playback-startup-speed-plan-2026-11-25.md) (25 November): Phases 1–5 implemented for 0.40.0 (including HTTP/3 streaming on Android 12+)
  - [Android 11 support handoff](handoff-android-11-2026-11-06.md) (6 November, updated 25–26 November): API 30 support back in 0.40.0, emulator lanes passing on API 30, 31, 33 and 36 for both editions
  - [Kyant liquid glass analysis](kyant-liquid-glass-integration-analysis-2026-11-11.md) and the [consolidated audit and roadmap](consolidated-audit-and-implementation-roadmap-2026-11-11.md) (11 November); [5.7 proposals](proposals-5.7-2026-11-12.md)
  - [0.40.0 release notes](release-notes-0.40.0.md)
  - The desktop app's plan is `PLAN.md` on branch `desktop/foundation` (worktree `.claude/worktrees/desktop`), with its 0.40.0 plan at `docs/desktop/release-0.40.0-plan-2026-11-14.md` there
- Records of 0.30.0 (released): [0.30.0 feature implementation](feature-implementation-plan-0.30.0-2026-11-07.md). The [excellence plan](RIFF_EXCELLENCE_IMPLEMENTATION_PLAN.md) is an earlier implementation record.
- [Riff and Riff+: the split plan](riff-plus-split-plan-2026-11-07.md): two editions from one codebase, what goes where, switching, release and checks, in stages; implementation and gate evidence are recorded in its log. Decisions behind it: [feature picks, 6 November](feature-picks-2026-11-06.md)
- [Riff 0.30.0 feature implementation plan](feature-implementation-plan-0.30.0-2026-11-07.md): Phase 0 split prerequisite, 24 feature designs, owner decisions and phased verification.
- [Implementation handoff](handoff-0.30.0-implementation-2026-11-07.md), with the implementation logs taking precedence after work resumed
- [Handoff for the feature plans of 0.30.0](handoff-feature-plans-2026-11-07.md): everything decided on 6–7 November, for the AI that writes the next plan
- [Idle playback investigation and implementation plan](idle-playback-investigation-plan-2026-11-01.md): signed-in mini-player resume after ten minutes, evidence, staged fixes and device acceptance
- [Owner's bug batch, 5 November](quality/owner-bug-batch-2026-11-05.md): search, Encore artists and pill, adaptive fade, sleep timer, guest-title lyrics, QQ's heading.
- [Android startup and warm-resume audit/fixes](quality/playback-startup-warm-resume-2026-11-04.md): pipeline, reference research, hypothesis verdicts, implementation and verification
- The feature plan (from 28 October 2026; all its features shipped in 0.20.0 except the dropped 6, 21 and 31): [feasibility and implementation plan](feasibility-glass-font-lyrics-artwork-2026-10-27.md), covering 33 features (Liquid Glass, Encore statistics, equalizer, Android Auto, Cast and more), with its Automix design in the [AutoMix engine report](automix-engine-report-2026-10-28.md) and the measurements for its stage 4 model in [Automix stage 4 groundwork](automix-stage4-groundwork-2026-10-30.md), and the [AutoMix research report of 31 October](Riff-AutoMix-Research-Report-2026-10-31.pdf) (state of the art and a three-phase roadmap; its Phase 1 is built)

Quality documents (`quality/`):

| Topic | Document |
|---|---|
| Final state, open items, readiness | [final-report.md](quality/final-report.md) |
| Architecture, ownership, static checks | [architecture.md](quality/architecture.md), [adr.md](quality/adr.md) |
| Testing and lanes | [testing.md](quality/testing.md), [ci-lanes.md](quality/ci-lanes.md), [deterministic-harness.md](quality/deterministic-harness.md), [build-identity-and-evidence.md](quality/build-identity-and-evidence.md) |
| Accounts and data | [sign-in-design.md](quality/sign-in-design.md), [account-scope.md](quality/account-scope.md), [state-and-migration.md](quality/state-and-migration.md), [privacy-controls.md](quality/privacy-controls.md), [local-export-import.md](quality/local-export-import.md) |
| Playback | [playback-state.md](quality/playback-state.md), [recovery.md](quality/recovery.md), [crossfade-and-audio.md](quality/crossfade-and-audio.md), [downloads.md](quality/downloads.md) |
| Provider | [provider-compatibility.md](quality/provider-compatibility.md) |
| Interface | [core-journeys.md](quality/core-journeys.md), [accessibility.md](quality/accessibility.md), [glass-controls.md](quality/glass-controls.md) |
| Performance | [performance.md](quality/performance.md) |
| Security and diagnostics | [security-review.md](quality/security-review.md), [exit-diagnostics.md](quality/exit-diagnostics.md), [update-notice.md](quality/update-notice.md) |
| Record of the work | [execution-ledger.md](quality/execution-ledger.md), [q18-bugs.md](quality/q18-bugs.md), [final-stretch-plan.md](quality/final-stretch-plan.md); [baseline.md](quality/baseline.md) (historical, Q00) |

## Historical records

Earlier plans, phase reviews, release candidates 0.9.0-rc1 to rc20 and the 0.10.0-rc1 notes, dated fixes and verification reports: `app-revamp-*`, `phase-*`, `release-notes-0.9.0-*`, `release-notes-0.10.0-rc1`, `update-2026-10-06`, `improvement-plan-*`, `remediation-plan-*`, `stress-test-*`, `overnight-*`, `motion-*`, `animation-*`, `lyrics-upgrade`, `playback-fix-*`, `sign-in-crossfade-fixes-*`, `downloads-crossfade-verification-*`, `artwork-fix-*`, `ui-polish-*`, `no-demo-update-*`, `spotify-feasibility-*`, `youtube-music-playback-check-*`, and at the top of the repository `MUSIC_APP_IMPLEMENTATION_PLAN.md` and `YTMUSIC_INTEGRATION_AGENT_GUIDE.md`. They describe the builds of their time and may name the project's earlier account or its earlier name, YouTube Music Glass.

Riff for Windows 0.51.0: [start here, handoff of 28 December](desktop/handoff-0.51.0-2026-12-28.md), [release notes](release-notes-0.51.0.md).

Windows desktop fix list: [start here, handoff of 23 December](desktop/handoff-desktop-list-2026-12-23.md), [the list and its progress](desktop/smoothness-and-cleanup-plan-2026-12-22.md).

Windows desktop OS integration: [Phase 4 evidence and held acceptance](desktop/phase-4-status.md), [SMTC bridge decision](desktop/adr-002-smtc-bridge.md).

Windows desktop everyday screens: [Phase 6 implementation and verification](desktop/phase-6-status.md), [Android/desktop parity register](desktop/parity-register.md).

Windows desktop listening: [current R1.13 supervised session and baseline](desktop/r1-13-listening-session-2026-11-14.md), [explicit audio recovery after repeated failures](desktop/audio-recovery-retry-status.md).

Windows desktop audio features: [Phase 7 implementation and unfinished acceptance](desktop/phase-7-status.md), [R2.30 transition integration](desktop/transition-integration-status.md), [approved native track-metadata decision](desktop/transition-native-metadata-proposal.md).

Windows desktop lyrics: [Phase 8 implementation and unfinished acceptance](desktop/phase-8-status.md), [R2.31 downloaded lyrics and cache lifecycle](desktop/downloaded-lyrics-status.md).

Windows desktop design shell: [Phase 5 implementation and acceptance](desktop/phase-5-status.md), [unfinished acceptance ledger](desktop/unfinished-acceptance.md).
