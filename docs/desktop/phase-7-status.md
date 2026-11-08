# Phase 7 — audio features

Started 9 November 2026 after the Phase 6 implementation checkpoint. **This phase is not accepted end-to-end.** The owner authorized continued implementation; existing Native/audio, screen, hardware, listening, publication and account gates remain unchanged. Work is confined to the desktop worktree.

## Implemented and verified components

| Task | Production behavior | Evidence / remaining acceptance |
| --- | --- | --- |
| 7.1 | Protocol 2.12 adds a bounded SetBlend command for Crossfade, Smart and Automix. The worker serializes slow configuration on its own bounded configuration executor, outside the IPC reader. Runtime configuration reaches the existing analysis/mixer implementation. Idle diagnostics avoid loading the native audio backend and explicitly report whether it is loaded. | Wire round trips, malformed lengths/unknown modes, strict old-client refusal, in-memory runtime choices and a real idle worker subprocess pass. That subprocess selects Automix and reports its mode/length, unloaded native backend and zero native sinks. It never loads a queue or opens an endpoint. Audible/recorded acceptance remains separate. |
| 7.2 | Host and SettingsStore own the mode, enabled state and plain-fade length. They are applied at startup/reload and changed with one configuration command, preserving queue/position/play intent. Late loaded lyrics resend bounded vocal facts for the current pair through PrepareSources without reloading. Updated facts invalidate an unstarted plan; a started blend retains its immutable plan and length. | One-command/no-LoadQueue host test, late-hint batch test, invalid preference fallback and 20-field settings/restart coverage pass. Mid-blend audible behavior and restored presentation ownership remain Tasks 7.4–7.7. |
| 7.3 | Settings → Playback contains the transition tile with Android’s mode labels and 1–12 second plain-fade range. Selecting a mode enables it. Smart/Automix explain their variable timing; the plain length slider is hidden for those modes. Slider accessibility clamps to the real range and keyboard movement uses whole seconds. | Actual offscreen pointer mode selection, accessibility range/change assertions and six compact/wide renders pass. Representative Crossfade/Automix pixels were inspected. Visible-window acceptance remains held. |
| 7.4 | Not implemented in this resumed batch. | Separate presented/audible entry ownership, history credit and mid-blend restore still need implementation and recorded verification. |
| 7.5 | MixerSpanRing preallocates 32,768 reusable timeline slots and prunes completed spans on every append. It preserves all timing/rate/sleep fields and never evicts unpresented audio. Steady plain/Smart renderer paths retain preallocated PCM and filter state. | Seven suites / 52 engine, clock, patch, speed, configuration and ring cases pass. Allocation counters measure zero bytes over 10,000 warmed blocks for ring retention and each renderer mode. Full mixer JFR on the actual recorded corpus, under the existing standalone/Native conditions, remains open. |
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

## Timeline allocation correction, 9 November

`MixerSpanRing` replaces `ArrayDeque<Span>` plus a fresh data object for every mixed block. The 350 ms producer headroom admits at most 16,800 queued frames; one 1,024-frame block plus one retained completed checkpoint makes 17,825 slots sufficient even for one-frame decoder reads. The fixed 32,768-slot pool covers that bound without growing. Pruning on append prevents a fast memory output from accumulating already-presented spans between the 10 Hz anchors. Ring overflow fails explicitly rather than silently discarding unheard audio; clearing releases retired entry references.

`span-ring-tests.log` / `span-ring-tests.json`: **seven suites / 52 tests PASS**, zero failures, including actual injected-memory mixer clock/queue/rate contracts. `component-allocations.log` / `component-allocations.json`: the warmed component counter test passes with **0 bytes** for 10,000 ring-retention blocks, **0 bytes** for 10,000 plain-render blocks and **0 bytes** for 10,000 Smart-render blocks (64 frames each). These are thread allocation counts under competing build load, not elapsed-time benchmarks, a complete mixer JFR audit or recorded/audible evidence.

The current other checkout continues its Android release lanes. Its processes are not interrupted. Standalone acceptance and the full desktop/PR lanes remain open. A broader desktop-only unit run uses a local, untracked init script to leave the existing LargeLibraryBenchmarkTest timing gate out while that load is present; normal Gradle/lane membership and targets are unchanged.


## Broader offscreen harness recovery

The first desktop-only broad run (`broad-non-timing-unit.log`) completed 456 cases with one failure: CollectionGridTest’s scene disposal threw `LayoutNode ... not found in RectList`. The asynchronous ImageComposeScene harness used Dispatchers.Unconfined, so an IO continuation could resume composition while the caller rendered or disposed the scene. Production UI uses its UI dispatcher. The asynchronous grid/table tests and gallery now keep creation, composition, semantics, rendering and disposal on one owned UI thread and suspend their polling loop so IO results return on that thread. Loading/title/request-count assertions and the ten-second deadline remain unchanged; the teardown failure is not ignored. The corrected broad run, `broad-non-timing-unit-fixed.log` / `.json`, passes **84 suites / 456 tests**, zero failures and zero skipped, with provider JVM verification also passing. The fresh thread-confined gallery also passes all 140 required images, with zero windows and a stable source fingerprint (final receipts below). This run excludes only the normal Native/recorded/codec task exclusions plus the locally deferred LargeLibraryBenchmarkTest; it does not close the full desktop lane or its standalone timing gate.

The source audit for Task 7.8 confirms that parity needs both Android paths: acquired-tail analysis (with the final-audible margin and minimum saved time), and the guarded 50 ms RMS watch. A Path-B-only switch would be incomplete. The seek-into-silence, repeat-one, last-item, episode/live/classical, active-blend and sleep guards must be retained. No silence control has been exposed yet. Task 7.10 also remains concrete work: DesktopProvider currently asks InnerTubeX for AudioQuality.AUTO; Windows cost querying exists, while network-specific quality, cache preferences and original/non-DRC response policy still need complete integration rather than a settings-only surface.


## Final packaged checkpoint, 9 November

The production source checkpoint is `273a86d`, following `9a51397` (Phase 6) and `4f05f93` (transition configuration). `final-gallery.log` / `gallery/phase7-thread-confined/verification.json` records **140 PNGs PASS**, zero windows and stable source SHA-256 `b71fd63221e1729296bb4364b4646c6e2122d8bfec71274088f2b5231f736337`. Raster median 205.54 ms / p95 937.29 ms under concurrent Android release work are not display-performance acceptance.

`package.log` / `package-audit.json` records a successful rebuilt distributable without launching it. Main JAR SHA-256: `32b03e09c5195d5aa9f5188508c66ab36058bb9207f18448cbbaaa68cee113a6`; Windows bridge SHA-256: `9b47efe62b8902921ba018c3ee87d0d98bb99284a88919bd8f56b48e3822b8ad`. The reusable `python -X utf8 scripts/desktop/audit-package.py --report artifacts/desktop/phase7/package-audit.json` verifies notices/changelog/licenses/provenance/launcher, exact built bridge bytes, test/probe exclusion, current transition classes and packaged `riff-audio/2.12` against the source protocol. It passed against this distribution.

These receipts close the local component/package checks described here. The phase’s recorded/audible, presentation/history, full mixer JFR, endpoint, silence, streaming-policy, standalone timing and full desktop/PR gates remain open.
