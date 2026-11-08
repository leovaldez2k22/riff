# Phase 7 — audio features

Started 9 November 2026 after the Phase 6 implementation checkpoint. **This phase is not accepted end-to-end.** The owner authorized continued implementation; existing Native/audio, screen, hardware, listening, publication and account gates remain unchanged. Work is confined to the desktop worktree.

## Implemented and verified components

| Task | Production behavior | Evidence / remaining acceptance |
| --- | --- | --- |
| 7.1 | Protocol 2.12 adds a bounded SetBlend command for Crossfade, Smart and Automix. The worker serializes slow configuration on its own bounded configuration executor, outside the IPC reader. Runtime configuration reaches the existing analysis/mixer implementation. Idle diagnostics avoid loading the native audio backend and explicitly report whether it is loaded. | Wire round trips, malformed lengths/unknown modes, strict old-client refusal, in-memory runtime choices and a real idle worker subprocess pass. That subprocess selects Automix and reports its mode/length, unloaded native backend and zero native sinks. It never loads a queue or opens an endpoint. Audible/recorded acceptance remains separate. |
| 7.2 | Host and SettingsStore own the mode, enabled state and plain-fade length. They are applied at startup/reload and changed with one configuration command, preserving queue/position/play intent. Late loaded lyrics resend bounded vocal facts for the current pair through PrepareSources without reloading. Updated facts invalidate an unstarted plan; a started blend retains its immutable plan and length. | One-command/no-LoadQueue host test, late-hint batch test, invalid preference fallback and 20-field settings/restart coverage pass. Mid-blend audible behavior and restored presentation ownership remain Tasks 7.4–7.7. |
| 7.3 | Settings → Playback contains the transition tile with Android’s mode labels and 1–12 second plain-fade range. Selecting a mode enables it. Smart/Automix explain their variable timing; the plain length slider is hidden for those modes. Slider accessibility clamps to the real range and keyboard movement uses whole seconds. | Actual offscreen pointer mode selection, accessibility range/change assertions and six compact/wide renders pass. Representative Crossfade/Automix pixels were inspected. Visible-window acceptance remains held. |
| 7.4 | Not implemented in this resumed batch. | Separate presented/audible entry ownership, history credit and mid-blend restore still need implementation and recorded verification. |
| 7.5 | Not implemented in this resumed batch. | The per-block Span allocation and full JFR allocation audit remain open. |
| 7.6 | Not measured in this resumed batch. | Diagnose plain versus blend loopback on the same device with aligned correlation; retain the existing 0.65 threshold. Native/audio hold and standalone condition apply. |
| 7.7 | Not accepted. | Current recorded corpus comparison and owner listening remain required. No new beat-matching tier is claimed. |
| 7.8 | Not implemented in this resumed batch. | Port the actual Android silence guards and PCM cases before enabling end-silence skipping. |
| 7.9 | Not implemented in this resumed batch. | Endpoint enumeration/selection and the owner’s real device-switch check remain open; exclusive mode stays disabled. |
| 7.10 | Not implemented in this resumed batch. | Quality/cache/metered/original-audio policy still needs the source audit, implementation and tests. |

## Implementation choices

The planned SetBlend signature gained an `enabled` Boolean alongside mode and length. Android enables transitions when a mode is selected. Keeping all three values atomic satisfies the one-command/no-reload requirement and avoids splitting the desired choice between a slow configuration acknowledgement and a separate enable command. Existing SetCrossfade remains compatible. Existing desktop preferences retain their two-second Crossfade default when the new fields are absent; no saved setting is silently lengthened.

Analysis-owner creation remains off the render/reader threads. Closing the mixer coordinates with owner creation to prevent a late configuration from leaking an analysis owner. Native initialization is tracked separately from diagnostics, so an idle or injected-memory runtime can report real configuration without initializing decoder/output libraries merely to read counters. Unavailable native process-handle telemetry is reported as null.

No dependency, model download, network destination, account write or audible acceptance was added. The existing model/planner is reused. Android’s timing/accuracy and owner-listening gates in the Automix report are not bypassed by exposing the controls.

## Receipts

`artifacts/desktop/phase7/configuration-tests.log` and `configuration-tests.json`: **seven desktop suites / 41 tests PASS**, zero failures, under competing Android build load. Suites: BlendConfiguration, TransitionTile, PhaseOneProtocolSafety, SettingsStore, DesignLint, AsyncControllerContract and TransitionFactsContract. Zero style-lint allowance remains enforced. `transitions/` contains the six test-only PNGs; no native window was created.

The package/gallery receipt in the Phase 6 ledger belongs to checkpoint `9a51397`. The newer Phase 7 source has not yet been accepted by the full desktop/PR lanes, standalone benchmarks, Native recorded tests or owner listening.
