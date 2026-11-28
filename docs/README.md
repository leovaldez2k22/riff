# Documentation

Updated 7 November 2026. Published release: 0.21.0 (35). Working Android source: unreleased 0.30.0 (36). Anything not listed under "Current" is a historical record, kept as written and marked as such at its top.

## Current

For people using Riff:

- [Features and behavior](features.md)
- [Privacy and permissions](privacy.md)
- [Release notes for 0.21.0](release-notes-0.21.0.md) (published on GitHub, 6 November 2026), [for 0.20.0](release-notes-0.20.0.md) (published on GitHub, 31 October 2026), [for 0.10.0](release-notes-0.10.0.md) (published on GitHub, 24 October 2026) and the [changelog](../CHANGELOG.md)
- [Security policy](../SECURITY.md)

For people building or changing it:

- [README](../README.md): build, phones, check lanes
- [Contributing](../CONTRIBUTING.md), [release signing](release-signing.md), [0.20.0 handover](handover-0.20.0.md) (moved to another laptop on 30 October 2026; 0.20.0 was published on 31 October, and its laptop setup notes still apply)
- [Dependency license inventory](dependency-license-inventory.md) and its [CSV](dependency-license-audit.csv); [third-party notices](../NOTICE.md); [asset provenance](../licenses/placeholder-art.md)
- The active Android plan: [0.30.0 feature implementation](feature-implementation-plan-0.30.0-2026-11-07.md). The [excellence plan](RIFF_EXCELLENCE_IMPLEMENTATION_PLAN.md) is an earlier implementation record.
- [Riff and Riff+: the split plan](riff-plus-split-plan-2026-11-07.md): two editions from one codebase, what goes where, switching, release and checks, in stages; implementation and gate evidence are recorded in its log. Decisions behind it: [feature picks, 6 November](feature-picks-2026-11-06.md)
- [Riff 0.30.0 feature implementation plan](feature-implementation-plan-0.30.0-2026-11-07.md): Phase 0 split prerequisite, 24 feature designs, owner decisions and phased verification.
- [Implementation handoff](handoff-0.30.0-implementation-2026-11-07.md), with the implementation logs taking precedence after work resumed
- [Unreleased 0.30.0 development notes](release-notes-0.30.0.md)
- [Handoff for the feature plans of 0.30.0](handoff-feature-plans-2026-11-07.md): everything decided on 6–7 November, for the AI that writes the next plan
- [Cache reduction plan](cache-reduction-plan-2026-11-13.md) (13 November 2026): the owner's ten picks for keeping less cached audio and artwork, in stages; plan only, not started
- [Wi-Fi sync and remote control plan](wifi-sync-and-remote-plan-2026-11-14.md) (14 November 2026): phone and laptop pair on the same Wi-Fi to sync Riff's data, hand off playback and control each other; ships in 0.40.0 with the desktop app; queued after the Automix overhaul and cache reduction, not started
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

Windows desktop OS integration: [Phase 4 evidence and held acceptance](desktop/phase-4-status.md), [SMTC bridge decision](desktop/adr-002-smtc-bridge.md).

Windows desktop everyday screens: [Phase 6 implementation and verification](desktop/phase-6-status.md), [Android/desktop parity register](desktop/parity-register.md).

Windows desktop listening: [current R1.13 supervised session and baseline](desktop/r1-13-listening-session-2026-11-14.md), [explicit audio recovery after repeated failures](desktop/audio-recovery-retry-status.md).

Windows desktop audio features: [Phase 7 implementation and unfinished acceptance](desktop/phase-7-status.md), [R2.30 transition integration](desktop/transition-integration-status.md), [approved native track-metadata decision](desktop/transition-native-metadata-proposal.md).

Windows desktop lyrics: [Phase 8 implementation and unfinished acceptance](desktop/phase-8-status.md), [R2.31 downloaded lyrics and cache lifecycle](desktop/downloaded-lyrics-status.md).

Windows desktop design shell: [Phase 5 implementation and acceptance](desktop/phase-5-status.md), [unfinished acceptance ledger](desktop/unfinished-acceptance.md).
