# Unfinished desktop acceptance

This is the carryover checklist when starting Phase 5 on 8 November 2026. **Implemented is not production accepted.**
Phase 4 source is committed as b010b54. Its automated receipts are in [Phase 4 status](phase-4-status.md).
Unticked acceptance checks below remain open regardless of later design changes or component-test passes.

| Gate | Required evidence to close it | Current restriction / next permitted work |
| --- | --- | --- |
| 4.1 Other apps' media keys | While Riff is running, physical Play/Pause still controls another selected media app. | Physical/interactive check held. No global VK_MEDIA registration is allowed in implementation. |
| 4.3 Windows overlay | Actual Windows overlay shows the real host track, state, artwork and progressing/seeked timeline. | Screen check held. Separate-process controlled WinRT observer passed; that is narrower evidence. |
| 4.5 Real transports | Physical media keys, headset and overlay Play/Pause/Next/Previous/Stop/Seek each reach the host once and reflect acknowledged playback. | Screen/hardware/audible checks held. Fake-session routing is only component evidence. |
| 4.7 Fallback decision | One press causes one action with SMTC and, if needed, focused APPCOMMAND on actual keyboards. Retain fallback only if necessary. | Fallback defaults disabled; do not enable it for the owner without the physical test. |
| 4.9 Explorer recovery | Restart Explorer, confirm exactly one restored Riff icon, current tooltip/menu state, restore and Quit still work. | Explorer/screen check held; do not restart the owner's shell in background work. |
| 4.10 Window lifecycle | Default close exits; opt-in close hides the existing peer, preserves its HWND/session/playback, restores/foregrounds correctly, explicit Quit removes tray and worker. Include unavailable-tray case. | Visible-window check held. Settings and pure close-policy tests passed. |
| 4.12 Real playback power | powercfg /requests shows SystemRequired only during confirmed native playback, no DisplayRequired; pause/stop/worker kill/exit clear it. | Audible Native/worker-kill check held. Actual controlled handle request/cross-thread clear passed without audio. |
| Phase-level PR gate | Required full repository PR lane passes against the final source, separately from the desktop lane. | Open; Android PR lane was not rerun for Phase 4. Do not describe desktop-only receipts as this gate. |

Earlier carryover, not repaired by Phase 4 or design work:

- ~~**2.15 cold seek**~~ **Done 11 November (R1.11):** indexed seek on range-request streams, 4.4 to 4.9 s before, 0.7 to 1.2 s after, sample-exact. SABR streams still decode from the start. Hardware playback after a seek stays under the listening hold.
- **2.16 phase exit:** Native acceptance, queue-edit soak and owner listening checks remain open. Run only with the machine alone and the relevant hold lifted. Prior eight-hour reliability obligations are not replaced by a short component run.
- **Provider version:** live evidence recorded on InnerTubeX 0.7.2 does not establish behavior on the current 0.11.2 dependency. Re-run current-version live journeys when permitted; see the capability matrix.
- **Physical/device/screen matrix:** earlier visible-window, endpoint, listening, scaling, monitor and long reliability checks retain their own evidence requirements. No offscreen PNG proves a displayed frame rate, Snap behavior or actual audio.

Screen/interactive work requires the owner's explicit instruction to start screen tests. Audible Native work retains
its existing hold. Until then, continue source implementation, isolated component tests, offscreen rendering and
non-audible verification. Publishing, pushing and real-account writes retain their separate owner gates.
Phase 5 implementation, automated receipts and its open screen acceptance are tracked in [Phase 5 status](phase-5-status.md) and PLAN.md.

Phase 5 corrected one carryover defect in 4.10: the custom caption Close button previously bypassed close-to-tray and dispatched Quit directly. It now shares the native window close-policy callback. Explicit Quit remains separate. The real HWND/hide/restore/exit acceptance above is still open.

Phase 6 screens and everyday parity are tracked in [Phase 6 status](phase-6-status.md) and the [exhaustive parity register](parity-register.md). Native `episodeSpeedAcceptance` and `downloadPlaybackAcceptance`, final packaged screen/chooser journeys, production 100k Library/Encore timing acceptance with the machine alone, the full desktop lane and the full PR lane remain explicit gates. D9 exclusions and approved mood-photo destinations do not lift any screen/audio/publication/account gate.

Phase 7 implementation and scoped receipts are tracked in [Phase 7 status](phase-7-status.md). Hardware-presented entry ownership, lyrics/transport projection and single-credit SQLite history now have injected-memory component evidence; this does not close recorded-corpus timing, real playback/Windows metadata, owner listening, loopback correlation, full mixer JFR or the full PR gate. Schema-4 session migration and repeat-one presentation have their own restore checks. Both end-silence paths now have generated-PCM/memory-mixer/lease/settings evidence; recorded-corpus and audible acceptance remain held. Streaming/cache/original-audio and boost controls now have scoped unit/HTTP-engine/provider-selection/pinned-cache evidence. Live provider and real playback acceptance remain separate. Endpoint selection now has durable fixed/default choice, bounded enumeration, checkpointed worker switching and memory/protocol/pointer evidence. Native enumeration and physical switching/listening remain open; subsequent desktop-only broad verification passed.


Phase 8 source implementation (8.1–8.7), exact automated receipts and desktop adaptations are recorded in [Phase 8 status](phase-8-status.md). D4's lyrics destinations are approved. The shared panel/focus/gap renderer, timing popup and relative shortcuts, image selection/render/copy/save paths and source-first romanisation controls are implemented. Remaining Phase 8 acceptance is R04/visible-window and monitor/large-text inspection, an actual OS image paste and owned Save As/cancel journey, and real playback/source timing/listening. The screen/audio holds still apply. Memory clipboard, injected UI actions, SQLite, offscreen and two-song metadata receipts cannot close those gates. Final full desktop (643 tests), all nine PR gates, 172 offscreen images and rebuilt package audit pass locally. Earlier failed attempts are retained in the status ledger; final release/account/data gates remain separate.

## R2.11 source drift tooling (11 November 2026)

This step adds no screen, listening or account acceptance and makes no player capability change. Its initial watch list covers 35 single-file register pairs, not every hand-port; 112 ambiguous or nonspecific eligible register rows remain outside it. The report currently flags Android `DesignTokens.kt` (3 commits) and `RiffApp.kt` (2 commits) against desktop `ArtworkMath.kt`. These are source-review warnings, not reconciled ports or closed parity rows; keep their baselines until the corresponding source has actually been reviewed. Register later hand-ports with the Android commit read. Existing owner screen/listening gates above remain open: `nativeAudioTest`, `nativeBackgroundTest` and audio-endpoint acceptance tasks were deliberately not run for this tooling-only step.

Automated R2.11 checks pass: seven drift CLI tests, 16 focused lane tests, the 247-test quality-script suite and the full desktop lane (120 suites / 644 tests, zero failures/skips; compile and provider-jvm PASS). The lane remains `PASS_LOCAL` with the two source-drift warnings. Receipts are under `artifacts/quality/lanes/r2-11-desktop/`. No extra owner decision is needed to close R2.11; no existing acceptance gate is closed by these results.

## R2.1 / D7 proposed account route (11 November 2026)

[ADR-003](adr-003-account-session.md) is **proposed, waiting for the owner**. Task 9.1 and D7 remain open. The recommendation is no sign-in as the safest currently substantiated route, but the owner must explicitly defer first-release account parity or hold release under D12; this spike changes neither requirement. Existing OAuth is limited YouTube metadata, not a Music session. WebView2 login and phone-session replay remain unproven, with no numerical account-ban assurance.

If WebView2 is selected, a concrete SDK/loader or wrapper, runtime distribution, licenses and exact download/update hosts need approval before acquisition testing; screen/account holds must be explicitly lifted for a personal compatibility check. If phone transfer is selected, a dedicated Android credential exporter/importer and secure handoff need separate approval: ordinary backups exclude credentials, and no `app/` change is authorized. Both cookie routes still need candidate/identity/rotation verification, host/worker generation fencing and separate account-only media/attestation acceptance. Neither DPAPI nor a passing fake proves those live outcomes. D8 account writes remain separately gated.

Focused existing DPAPI/isolation and stale-account checks passed (2 tests, zero failures/skips; `artifacts/desktop/r2-1-focused.log`). Full offline desktop lane PASS_LOCAL: compile/unit/provider-jvm PASS, 120 suites / 644 tests, zero failures/skips, no flake rerun; the existing two source-drift warnings remain advisory. Receipts are at `artifacts/quality/lanes/r2-1-desktop/`. No runtime capability or parity status changed; capability matrix and parity rows remain unchanged. No login, export/import of credentials, real account call, password/token entry, app window, `nativeAudioTest`, `nativeBackgroundTest` or audio-endpoint acceptance task ran. The existing screen/listening/account holds remain in force.
