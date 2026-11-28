# Manual audio recovery after repeated output failures · 14 November 2026

**Implemented and verified headlessly: 31 focused tests and final desktop lane PASS_LOCAL (1,150 tests / 229 suites, zero failures/skips). Actual speaker retest pending.** Work stays in the desktop worktree on desktop/foundation. No app/ edit, native engine change, new host/library, account operation or agent playback/window launch.

## Trigger and behavior

During R1.13 the owner reported working headphones but Google speaker errors saying `IllegalStateException: Audio engine closed`. Leaving the speaker selected, waiting ten seconds and pressing Play still failed. Further headphone reconnect testing then became impossible because no song played. The owner also could not close the development app: its error dialog named a missing OS integration contract class.

The host permits three automatic engine recoveries in sixty seconds. Once exhausted, it previously retained the closed mixer connection and sent later Play commands to it. A new injected-output test reproduced this failure before the implementation change. This establishes a host recovery defect; it does not identify why the real speaker initially fails or certify Bluetooth compatibility.

The host now records that explicit recovery is needed when the automatic budget is exhausted, cancels automatic resume intent and displays an actionable paused notice. Explicit Play recreates Riff’s owned worker once, handshakes and reloads the queue at the last paused/heard checkpoint before applying current play intent. Automatic route events do not bypass the exhausted budget. A persistent endpoint failure gets one recovery per user Play; the automatic budget is not reset. Manual Pause during the rebuild cancels playback. Selecting a new output clears the pending-recovery flag after that selection has rebuilt/configured the worker.

## Tests and evidence

Ignored directory: artifacts/desktop/r1-13-listening-20261114.

| Run | Result | Evidence |
|---|---|---|
| New manual-Play-after-fourth-fault regression before production change | 0 pass / 1 fail; explicit Play remains stopped | device-recovery-red.log / .xml |
| First recovery patch + output/route tests | 29 pass / zero failures/errors/skips | device-recovery-focused.log / device-recovery-focused-results/ |
| Added pause/persistent-failure scenarios | 29 pass / 2 fail; new exact-position assertions incorrectly assumed the original fixture position across earlier fault cycles | device-recovery-edge-failures.xml |
| Corrected checkpoint assertions + full focused batch | **31 pass / three suites, zero failures/errors/skips** | device-recovery-final-focused.log / device-recovery-final-focused-results/ |
| Final desktop lane | **PASS_LOCAL: 1,150 tests / 229 suites, zero failures/skips; compile/provider-jvm PASS** | device-recovery-desktop-lane.log; artifacts/quality/lanes/desktop-20261114T180240Z/lane-summary.json |

The two new assertions now compare exactly with the actual paused checkpoint captured before the user retry, rather than the fixture’s initial position; strict equality is retained. No timing, retry-budget, position-equality or production audio threshold was relaxed. No flaky-test waiver was used. Tests inject memory outputs and endpoint failures; they do not open a hardware audio sink. Native/background/recording/soak evidence is not inferred from them.

## Development-app close failure and manual session

At the owner’s request for help closing Riff, process identities were checked by exact desktop main class, worktree and worker parent. Only the development MainKt process and its child AudioWorkerMain were force-stopped; readback confirmed both gone. No other Java/Gradle process was stopped. The missing-class dialog is consistent with a development process reading changing build output during compilation, but no runtime stack trace proves that cause. The current output contains OSIntegrationContractKt.class, and MainKt.class references that same contract class. Keep Riff closed during compilation; do not claim this host recovery change repairs a separate close-handler defect or packaged close acceptance.

Owner requested finishing manual checks first because time was limited. Playback failure then blocked the remaining sequence, so headless recovery validation resumed. Prior listening observations remain recorded in the [session ledger](r1-13-listening-session-2026-11-14.md). Reconnect opt-out did not pass: playback stopped before it could be checked. Google startup/pause/resume/transitions and reconnect off/on still require owner retest. The intermittent seek restart remains owner-deferred. No R1.13 or phase exit checkbox closes from this change.

## Files changed

- desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt: explicit one-shot recovery after exhausted automatic retries, shared worker reset/reload and paused guidance.
- desktop/src/test/kotlin/com/musicglass/desktop/OutputDeviceContractTest.kt: deterministic endpoint invalidation, exhausted-budget/manual retry, Pause during retry and persistent-failure bounds.
- PLAN.md: dated Task 2.16 checkpoint, without closing R1.13 or including unrelated working changes.
- docs/desktop/audio-recovery-retry-status.md: this diagnosis, behavior, receipts and remaining gates.
- docs/desktop/output-resume-status.md: link the later recovery correction and retained real-device acceptance.
- docs/desktop/phase-3-status.md: phase-exit checkpoint and unresolved speaker acceptance.
- docs/desktop/recovery-audit-2026-11-11.md: current R1.13 recovery evidence and retained open status.
- docs/desktop/capability-matrix.md: explicit-retry behavior with hardware acceptance still pending.
- docs/desktop/r1-13-listening-session-2026-11-14.md: playback/close failure, interrupted checks and recovery validation.
- docs/desktop/unfinished-acceptance.md: actual speaker/reconnect retests and deferred seek.
- docs/README.md: index the recovery status.

No Android parity row or source watch changes: this is desktop worker-lifecycle recovery, not a new Android port. No push or publication.

Final verification reports only the existing non-blocking Android source-drift advisory. Native/hardware tests and the actual app close path were not rerun for this host-only fix. Local commit stages only this correction and its documents; unrelated release-plan work is excluded. Riff remains closed for the owner to restart when ready.

## Restarts from another thread, 21 November 2026

Owner report: playback "sketchy, sometimes saying handshake required". The worker is restarted from the playback lane
and from the Music session's sign-in checks. Two faults followed, both fixed in `DesktopAudioBridge`:

- A command could reach a new worker before its handshake and be refused. Commands now go only to a connection whose
  handshake succeeded; otherwise the bridge shakes hands first (commit bc438f9).
- A command waiting for its answer when another thread restarted the worker was never failed, because the old
  connection's reader only failed requests while it was still the current connection. It sat out its whole timeout,
  120 s (180 s for a queue load). Each request now records its connection; a restart fails that connection's requests
  at once and they are sent again on the new worker after its handshake.

`BridgeRestartTest` runs both against a child-process worker that refuses commands before its handshake; the second
test times out on the old bridge and passes on the new one. Not yet heard in the app (listening hold).
