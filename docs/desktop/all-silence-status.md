# Skip all silence · R2.29 / PLAN 7.11

**Implemented headlessly, 14 November 2026.** Owner started the named follow-up after numbered Steps 27–28, retaining the screen/speaker/account holds. Scope and Done when are PLAN 7.11 and the recovery audit; no separate numbered R2.29 brief existed. Read the shared briefs README in full, worktree AGENTS.md, PLAN entry, R2.10 source audit, Android AudioBoostSettings/SettingsSound/AudioTransitionCoordinator, existing decoder/buffer/mixer/span/protocol/host/settings/history/scrobble and silence tests. Source read at b3e7aa7b7820aa4c3ee3cd2052e871240cde62af. No R2.30/R2.31 work started.

## Behavior and source corrections

Settings → Playback → All silence exposes **Skip all silence**, default **Off**, independent of end-silence skipping. The boolean survives checkpoint/settings restart and worker recovery, and maps Android audio_boost.skip_all_silence through allowlisted backup import/export. There are now 35 durable settings. Enabling/disabling does not seek, recreate output, revise the queue or change timeline epoch. Seek/load/manual selection clear old pending audio; disabling drains the old policy's retained tail exactly once.

Android's shipped AudioTransitionCoordinator sets main.skipSilenceEnabled, delegating to the default **Media3 1.11.1 SilenceSkippingAudioProcessor**. It does not use SilenceWatch's end-silence threshold or remove every zero sample. The locally cached Gradle-pinned bytecode establishes:

- Candidate ring 100 ms at 48 kHz (4800 frames), half-ring 50 ms at each retained edge.
- A frame is noise if either PCM16 channel exceeds magnitude 1024; threshold equality is quiet.
- Long quiet retains 20% internally, at most two seconds per quiet run, with 10% retained quiet gain and integer-percentage fade-out/in. Short quiet passes through unchanged.
- The legacy 20 ms padding constant exists but is unused by the default constructor. PLAN now records the actual rules.

Desktop ports the rules into preallocated stereo Float32 buffers without adding Media3 to the runtime. Float precision stays intact; quiet gain differs from PCM16 integer truncation by at most one PCM16 step in the independent oracle. Its fixed 48 kHz shared mixer applies shortening after existing Sing/speed/pitch/EQ/mixing. Classification happens **before master volume/sleep fade**, so muting music never turns it into a candidate. The PCM kept for output already includes those gains. The shared mix protects audible incoming audio and keeps both deck clocks aligned; this deliberately adapts Android's separate main-player processor to desktop's common output clock.

Both original deck positions and occurrence ownership are attached to uncompressed input spans. Retained ranges create hardware-output spans; skipped frames advance source/lyrics positions but never increment hardware frames or heard time. Queue/blend/repeat/sleep semantics use original content time; durations remain original. Partial output writes and visualizer taps include accepted kept PCM only. True EOF drains the final retained edge; temporary decoder stalls do not end a quiet run. Bounded rings cover the 100 ms hold and producer headroom. Processor allocation counters are component evidence, not a full-mixer JFR claim.

The owner's classical protection remains unchanged for **end** silence. The explicit all-silence option, like Android, also affects classical music, episodes, repeat and sleep playback. No native decoder/C++ edit was required; no new host, library, account operation, sound or app window was used.

## Tests and receipts

**97 focused tests / 18 suites PASS**, zero failures/errors/skips. Includes 7 processor cases, 9 real mixer/partial-memory-output cases, 2 actual settings UI/host cases and the independent Media3 bytecode oracle, plus existing end-silence, settings/restart, span/presentation, SQLite history, scrobble clock, protocol, Sing integration and Android backup import/export regressions. Receipt `artifacts/desktop/r2-29-silence/final-focused/counts.json` and XML copies; log `final-focused.log` in the same evidence directory.

Checks include exact disabled PCM after existing DSP; one second of interior quiet retains 280 ms; two seconds of all-quiet source retains 480 ms; long quiet caps at two seconds; noise in one channel protects the frame; threshold/fades; independent input partitions; original duration and within-buffer content mapping at 2×; seek into original time; incoming sound during a blend; repeat/sleep occurrence boundaries; mute, pause/toggle and pending-tail drain; strict frame counts; no render objects from the warmed processor; unchanged end-silence/classical behavior; persisted default-off settings and actual backup round trip. SQLite heard-time test advances source position by nine seconds while crediting only two seconds of hardware output.

The oracle executes the actual cached 1.11.1 processor and common classes in an isolated test-only loader. AAR SHA-256 pins match gradle/verification-metadata.xml:

- media3-exoplayer: 588592baec110837c33ce0c82bb76464203e6b0621177bbe5d88779001a6f1ed
- media3-common: 50813cf219c7c93ed8a32a750891ca6d1280729ecf7a90c49567adacd67ef31b

Temporary Util/Preconditions shims provide platform-free plumbing only, never silence decisions. On identical 1.1-million-frame PCM at 97/1024 input partitions, retained/skipped counts agree exactly and maximum sample error is ≤1/32768. No reference jar is added to Gradle dependencies or distribution. SHA pins are checked before loading. Local inspected bytecode is ignored evidence, not modified Android code.

Initial new test failures were reproduced alone and corrected: two expected raw/unmuted PCM without the existing 5 ms master-volume ramp; one expected every pending frame on disable instead of Media3's retained 50 ms edge plus 20% interior. No production audio assertion was relaxed, and no test receives a flaky exception. Final focused results have zero failures/skips. Existing known flakes were not encountered in focused runs.

**Four offscreen PNGs / zero windows** show real All/End silence controls On/Off at 800×600 and 1280×800: `artifacts/desktop/gallery/r2-29-all-silence/manifest.json`; log `artifacts/desktop/r2-29-silence/gallery.log`. The On 800×600 render was inspected; actual Settings → Playback navigation and toggle dispatch are exercised by ImageComposeScene tests. Real keyboard/DPI/large-text checks remain held.

Production JAR resource audit: exact packaged Apache license, no Media3 or oracle/shim classes. `artifacts/desktop/r2-29-silence/bundle-audit.json`. Decoder/native C++ files were not touched; endpoint-opening nativeAudioTest/nativeBackgroundTest/acceptance tasks were deliberately not run. No codec behavior change or new artifact required an offline download.

**Final desktop lane PASS_LOCAL: 1120 tests / 223 suites**, zero failures/errors/skips; compile and provider-jvm PASS. Receipt `artifacts/quality/lanes/r2-29-desktop-final/lane-summary.json` and `desktop-unit.json`; log `artifacts/desktop/r2-29-silence/desktop-lane.log`. No flaky rerun or waived failure; only the two pre-existing ArtworkMath source-drift advisories. The final lane includes the exact pinned Media3 oracle and all new tests.

Register coverage: 290 Android files, zero missing, **75 unfinished rows**. AudioBoostSettings is adapted; SettingsSound retains R3.2/R3.4 whole-file layout work, and transition/analysis work remains R2.30. Source watches total **347 pairs**, with only the two older ArtworkMath drift advisories. The source audit's historical missing-control notes are explicitly superseded by its R2.29 follow-up note.

## Documents and owner acceptance

PLAN 7.11 records completion, Media3 defaults/default-constructor correction, Float32/shared-mix adaptation and actual gates. Recovery audit/capability/register/source watches/brief README/source-audit follow-up agree. Privacy records local PCM examination and boolean backup; SBOM/NOTICE/full Apache license record algorithm provenance without a new runtime library. No pending product choice for this task.

**Owner checks still held:** R1.13; hear quiet edges/fades/cuts with music, speech, classical, different speeds/pitch/Sing and transitions. Check lyric position jumps, seek into quiet, toggles/pause/restart, repeat/sleep, real history/scrobbles and phone backup. Inspect actual Playback panel with keyboard, narrow/large-text/DPI. nativeAudioTest, nativeBackgroundTest, real endpoint, recording/loopback/timing/JFR and soak are not replaced by generated PCM or memory output. See unfinished-acceptance.md. Do not start R2.30 until assigned.

## File ledger

One line per changed file, relative to this worktree. Generated receipts, copied reference jars and test audio stay ignored.

- `NOTICE.md` — Attribute the Media3 silence-shortening algorithm.
- `PLAN.md` — Close 7.11 with corrected Media3 defaults and explicit held acceptance.
- `desktop-data/src/main/kotlin/com/musicglass/data/AndroidBackupImporter.kt` — Allowlist and validate the Android all-silence boolean.
- `desktop/build.gradle.kts` — Package the full Apache license without adding a dependency.
- `desktop/src/main/kotlin/com/musicglass/desktop/AudioContract.kt` — Protocol 2.22 and new all-silence command.
- `desktop/src/main/kotlin/com/musicglass/desktop/AudioIpcTransport.kt` — Encode/decode the independent command on unused tag 0x29.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAudioRuntime.kt` — Dispatch the command to the mixer.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopBackupExport.kt` — Export Android-compatible all-silence preference.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopBackupImport.kt` — Apply imported preference through the real host command.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDualDeckMixer.kt` — Shorten shared quiet PCM with mapped content clocks, policy drain and timeline resets.
- `desktop/src/main/kotlin/com/musicglass/desktop/MixerSpanRing.kt` — Expose the retained last span for occurrence-start continuity; document the 100 ms drain capacity bound.
- `desktop/src/main/kotlin/com/musicglass/desktop/audio/AllSilenceProcessor.kt` — Implement bounded Float32 Media3 quiet retention and original-range output.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt` — Replay policy at startup/recovery and checkpoint it.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` — Add default-off setting and typed playback command.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/PlaybackController.kt` — Persist and dispatch toggles without queue/seek changes.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/SettingsStore.kt` — Serialize/restore durable field 35 and old-file default.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/SettingsStage.kt` — Expose separate All/End silence cards and reusable actual controls.
- `desktop/src/test/kotlin/com/musicglass/desktop/AllSilenceMixerTest.kt` — Exercise exact PCM, partial writes, clocks, seek, speed, blending, repeat/sleep and policy drain.
- `desktop/src/test/kotlin/com/musicglass/desktop/AllSilenceProcessorTest.kt` — Verify retention, cap, threshold, fades, reset, partitions and zero warmed allocations.
- `desktop/src/test/kotlin/com/musicglass/desktop/AllSilenceSettingsTest.kt` — Click real settings and verify one host command without queue movement.
- `desktop/src/test/kotlin/com/musicglass/desktop/DesktopBackupExportHostTest.kt` — Verify exported/imported preference with real local transfer flow.
- `desktop/src/test/kotlin/com/musicglass/desktop/Media3SilenceOracleTest.kt` — Compare pinned original Media3 bytecode with Float32 implementation offline.
- `desktop/src/test/kotlin/com/musicglass/desktop/PhaseOneProtocolSafetyTest.kt` — Require 2.22 and reject old worker.
- `desktop/src/test/kotlin/com/musicglass/desktop/PresentedListeningHistoryTest.kt` — Prove content jumps do not earn skipped heard time.
- `desktop/src/test/kotlin/com/musicglass/desktop/RouteContractTest.kt` — Update the exact protocol contract.
- `desktop/src/test/kotlin/com/musicglass/desktop/SettingsStoreTest.kt` — Cover field 35 and actual persisted restart.
- `desktop/src/test/kotlin/com/musicglass/desktop/SingIntegrationTest.kt` — Keep protocol expectation aligned.
- `desktop/src/test/kotlin/com/musicglass/desktop/ui/AllSilenceGallery.kt` — Render actual controls at two sizes and both states.
- `desktop/src/test/kotlin/com/musicglass/desktop/ui/OffscreenGallery.kt` — Register all-silence gallery mode.
- `docs/desktop/all-silence-status.md` — Record source, implementation, tests, limits and this file ledger.
- `docs/desktop/audio-lyrics-source-audit-2026-11-12.md` — Resolve historical R2.29 missing-control notes without closing R2.30.
- `docs/desktop/capability-matrix.md` — Record all-silence capability, 35 settings and 75 unfinished rows.
- `docs/desktop/parity-register.md` — Adapt AudioBoostSettings while retaining other whole-file tasks.
- `docs/desktop/phase2-briefs/README.md` — Record owner-authorized headless R2.29 follow-up scope.
- `docs/desktop/ported-files.json` — Watch new hand ports and annotate existing relevant source pairs.
- `docs/desktop/recovery-audit-2026-11-11.md` — Mark R2.29 implemented headlessly.
- `docs/desktop/sbom.md` — Record algorithm license and pinned test-only reference.
- `docs/desktop/unfinished-acceptance.md` — Retain concrete real listening/screen/endpoint checks.
- `docs/privacy.md` — Describe local PCM inspection and boolean backup only.
- `licenses/MEDIA3-APACHE-2.0.txt` — Retain the full Apache 2.0 license.
