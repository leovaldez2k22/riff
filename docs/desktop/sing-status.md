# Sing · R2.27 / Step 28

**Implemented headlessly, 14 November 2026.** Owner approved bundling Android's model and, after the full instrumental measurement, chose **prepare ahead**. The original remains playable during preparation; removal is a persisted, default-off switch. Now Playing → Sing opens management; Settings → Library → Clear Sing instrumentals opens the same confirmed-clear panel. R1.13 remains held under the owner's headless authorization for Steps 27–28. Hearing, real screen, installer, endpoint, recording and soak acceptance are separate.

## Sources, implementation and adaptations

Read the briefs README in full, Step 28, PLAN 12.21, Android Sing.kt / SingDsp.kt / SingDialog.kt and both Sing test classes, conversion notes, DesktopBeatRuntime and BufferedAudioDeck. Android read snapshot: 1fbd5b931bc1e35688c4429c746dab4f914e4eff. All named seams exist. BufferedAudioDeck already accepts a decorated decoder factory, so no class edit was needed. There are 338 watched source pairs including 23 Sing pairs; only the two old ArtworkMath advisories remain.

- Bundle the **78,610,631-byte** Spleeter model, SHA-256 **6fab07d704beb79a562f4f2244583400a688d34606e3108a8d6ff05a1640e4ce**, with a checked Gradle copy and MIT resource. Atomic extraction/hash verification before mapped CPU inference, four threads, disabled telemetry and bounded cancellation. Automix keeps its existing two-thread options. No new host, dependency or download.
- Port Android's periodic 4096 Hann / 1024 hop, 4096 leading zeros, 512×1024×2 magnitudes, average high-bin mask extension, inverse synthesis and padding cut. Independent Android arithmetic/FFT oracle verifies it. Windowed-sinc resampling and mono doubling/averaging remain; >2 source channels refused. Desktop's fixed 48 kHz stereo decoder is adapted using original channel metadata into the same 44.1 kHz Android chain and back to 48 kHz.
- No-cap, 2 GiB free-space LRU instrumental cache: atomic part/fsync/rename, hashed account/source/model identities and 16-bit PCM. Cache v2's whole header+PCM integrity footer strengthens Android v1 to detect same-length damage required by the brief. Explicit FileChannels avoid retained Windows PCM mappings. Damaged cache is ignored/deleted and can be re-prepared; changed local fingerprints use a new reference.
- Sources are borrowed local files, completed public-download deletion leases, or an already-complete worker playback-cache snapshot. **No Sing provider request or missing-byte acquisition.** Incomplete streams stay loading and poll only while the panel is open. Episodes/live/multichannel cannot be replaced. Current/incoming deck exports recheck ownership before handoff; UUID staging transfers have bilateral cancellation and late-result cleanup.
- Actor-owned panel/policy and serialized model worker: account/generation fences, 10 Hz progress, stop/clear/source/model cleanup. Queued cancellation, unused cache-hit leases and late deliveries are tested. Panel close releases idle inputs but permits preparation to finish. Account departure cancels work, rejects stale actions/results and clears departed private instrumentals, preserving separate local/guest stores. Clear waits behind cancelled inference before removing files, preventing late republish.
- Private protocol **2.21** carries scoped references and replayable generation-fenced policy. Replacement precedes speed/pitch, shares the original absolute content frame and uses Android's 30 ms glide. Toggle does not seek/reset epoch/recreate output; already buffered audio may delay the change. Missing cache retains original PCM. Render-loop allocation/visualizer regressions remain covered.

## Full-song measurements and owner decision

Two owner-selected local recordings were copied into ignored storage and processed sequentially using actual model/FFmpeg, silently. No media or generated PCM is committed, uploaded or shipped. Vocal copy SHA matched the original and its source size/mtime stayed unchanged. Instrumental SHA `2de51c699c8176186b540bc96e81148866fe14b3cb65ccea8406991ddc8d1e1f`; vocal SHA `7d2315b843a7f287741fd57e557eb58b3e4f4ffe4a8e2acabe6f9706cb10f29f`.

| Full recording | Duration | Preparation | Speed | Peak working set | Process CPU / share of 12 logical CPUs | Model load / chunks / max chunk |
|---|---:|---:|---:|---:|---:|---:|
| Instrumental | 307187 ms | 60903 ms | 5.043850× | 1151664128 bytes | 124.03125 s / 16.9711% | 1585 ms / 26 / 646 ms |
| Vocal | 351108 ms | 45469 ms | 7.721768× | 1157697536 bytes | 110.1875 s / 20.1942% | 753 ms / 30 / 467 ms |

OS peak pagefile/commit counters: 1314570240 / 1316802560 bytes. Process high-water includes the whole JVM/native workload. Both ended with zero native decoders/sinks and zero windows. Nonfatal FFmpeg M4A timestamp warnings did not prevent complete preparation/cleanup. Receipts under `artifacts/desktop/r2-27-sing/`: `full-song-benchmark/measurement.json`, `full-song-vocals-benchmark/measurement.json`, and copied-source provenance. Logs in artifacts/desktop: `step28-full-song-benchmark.log`, `step28-full-song-vocals-benchmark.log`.

Owner chose prepare ahead after the full instrumental result; throughput does not prove glitch-free real-time operation or vocal quality. No real-time mode is offered. The earlier 27.861 s smoke / 4.618 s is historical only. Its initial memory-query pseudo-handle error was corrected from the 32-bit overload to −1L and rerun; processing assertions were unchanged.

## Verification

**74 focused tests / 14 suites PASS**, zero failures/errors/skips; no known-flake exception. SingDspTest, SingStoreTest, SingParityTest, SingPlaybackTest, SingUiTest, SingIntegrationTest, SingHostTest, SettingsStoreTest, RouteContractTest, PhaseOneProtocolSafetyTest, VisualizerTest, VisualizerUiTest, SteadyRenderAllocationTest, BeatModelTest. Covers four unchanged Android DSP cases, independent oracle, one-byte model rejection, damaged header/PCM reprepare, LRU/mono/resampling, frame-aligned decoder/deck switching, actual panel actions, IPC/source/account/cancel/clear and persistence. Receipt `artifacts/desktop/r2-27-sing/final-focused/focused.json` and XMLs; `artifacts/desktop/step28-final-focused.log`. Earlier compile/test-helper issues were corrected and rerun; no new flake or weakened frame assertion.

**Actual native memory-output pipeline PASS:** approved full vocal song and its real prepared PCM; original/instrumental maximum sample error **0.0**, native SoundTouch speed **1.25** / pitch **+2**, bidirectional toggles, unchanged epoch, **1 ms** max clock drift across 12 anchors (within one processed buffer). Zero decoder/sink/tempo/MMCSS handles and zero windows on exit. `artifacts/desktop/r2-27-sing/pipeline/pipeline.json`, `artifacts/desktop/step28-real-pipeline.log`. TestPcmOutput only; no WASAPI.

**Native codec PASS: 11 tests / two suites**, zero failures/errors/skips, decode only. `artifacts/desktop/r2-27-sing/native-codec.json`, `artifacts/desktop/step28-native-codec.log`.

**12 offscreen PNGs / zero windows**, six panel states at 800×600 and 1280×800; actual action/clear confirmation behavior also tested. `artifacts/desktop/gallery/r2-27-sing-final/manifest.json`, `step28-final-gallery.log`; ready/prepare/progress images inspected. Production JAR contains exact model and MIT resource without test benchmark/probe classes: `artifacts/desktop/r2-27-sing/bundle-audit.json`. This is not installer acceptance.

**Final desktop lane PASS_LOCAL: 1100 tests / 219 suites**, zero failures/skips; compile and provider-jvm PASS. Receipt `artifacts/quality/lanes/r2-27-desktop-final/lane-summary.json`, unit counts in `desktop-unit.json`; log `artifacts/desktop/step28-final-lane.log`. Two existing ArtworkMath source-drift warnings remain advisory; no Sing drift or flaky rerun. The earlier foundation lane (1085 / 217) is historical, superseded by this integrated run.

Coverage: **290 Android files, zero missing, 76 unfinished**. Sing.kt, SingDialog.kt and SingDsp.kt are adapted. No native C++ or app/ file changed; no app window, speaker output, account action or network download used.

## Documents and owner checks

PLAN 12.21 follows shipped Android and owner decisions: bundle instead of old Q20 download, prepare ahead instead of undecided real time, reuse existing BufferedAudioDeck factory and adapt fixed 48 kHz decoding. It records full-song costs/cache-v2 rationale. Recovery audit/capability/register/source watches/privacy/SBOM/NOTICE/brief authorization agree; settings count is 34. This closes the numbered headless step, not the whole recovery plan.

**Owner checks:** R1.13; hear vocal quality, switching/seeking/speed/pitch/transitions and fallback on real music. Check panel/progress/stop/retry/confirmed clear, keyboard/Escape, DPI/large text; actual completed-download/fully-cached-stream behavior, private-account departure, low-space LRU and installer footprint. nativeAudioTest, nativeBackgroundTest and endpoint acceptance/recording/soak remain held. No bundling/delivery decision remains pending. See unfinished-acceptance.md. No unnumbered follow-up started.

## File ledger

One line per changed file, relative to this worktree. Evidence/media remain ignored.

- `NOTICE.md` — Include desktop in Spleeter attribution.
- `PLAN.md` — Close 12.21 with decisions, source corrections and performance evidence.
- `desktop/build.gradle.kts` — Verify/copy model and MIT license; add silent benchmark/pipeline tasks.
- `desktop/src/main/kotlin/com/musicglass/desktop/AudioContract.kt` — Protocol 2.21 with bounded Sing policy/source/reference commands.
- `desktop/src/main/kotlin/com/musicglass/desktop/AudioIpcTransport.kt` — Encode/decode scoped references and new commands.
- `desktop/src/main/kotlin/com/musicglass/desktop/AudioWorkerMain.kt` — Export sources off the control lane.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAudioBridge.kt` — Replay desired generation-fenced policy after worker restart.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAudioRuntime.kt` — Apply replacement policy and complete-source exports; prune stale references.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDualDeckMixer.kt` — Decorate before tempo/pitch and export current/incoming complete sources.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopHost.kt` — Inject owned model/source/decoder test seams.
- `desktop/src/main/kotlin/com/musicglass/desktop/DesktopWorkspace.kt` — Present Sing overlay.
- `desktop/src/main/kotlin/com/musicglass/desktop/audio/Sing.kt` — Atomic integrity LRU store and complete-file preparation.
- `desktop/src/main/kotlin/com/musicglass/desktop/audio/SingDsp.kt` — Exact Android STFT/mask/resampling/mono chain.
- `desktop/src/main/kotlin/com/musicglass/desktop/audio/SingModel.kt` — Pin/extract/hash model and own bounded CPU inference.
- `desktop/src/main/kotlin/com/musicglass/desktop/audio/SingPcmDecoder.kt` — Frame-aligned replacement and 30 ms glide.
- `desktop/src/main/kotlin/com/musicglass/desktop/audio/SingSources.kt` — Scoped fingerprints and cancellable source transfer.
- `desktop/src/main/kotlin/com/musicglass/desktop/audio/SingWork.kt` — Serialize preparation, progress, cancellation and clear.
- `desktop/src/main/kotlin/com/musicglass/desktop/automix/DesktopBeatRuntime.kt` — Share CPU options, preserving Automix policy.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt` — Own controller, references, source metadata and ordered shutdown.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` — Add switch, ephemeral view and fenced actions.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/SettingsStore.kt` — Persist default-off switch as field 34.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/ShellCommands.kt` — Route actions with stale account/key rejection.
- `desktop/src/main/kotlin/com/musicglass/desktop/host/SingController.kt` — Connect panel, worker, source leases, accounts and preparation.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/SingPanel.kt` — Prepare/progress/stop/switch/retry and confirmed-clear UI.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/NowPlayingStage.kt` — Add functional Sing entry.
- `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/SettingsStage.kt` — Add Library clear-management entry.
- `desktop/src/test/kotlin/com/musicglass/desktop/PhaseOneProtocolSafetyTest.kt` — Reject obsolete protocol after 2.21 bump.
- `desktop/src/test/kotlin/com/musicglass/desktop/RouteContractTest.kt` — Update protocol route contract.
- `desktop/src/test/kotlin/com/musicglass/desktop/SettingsStoreTest.kt` — Verify field 34 and actual host restart persistence.
- `desktop/src/test/kotlin/com/musicglass/desktop/SingBenchmark.kt` — Measure actual full-song time/CPU/peak memory/cleanup.
- `desktop/src/test/kotlin/com/musicglass/desktop/SingDspTest.kt` — Retain four unchanged Android cases.
- `desktop/src/test/kotlin/com/musicglass/desktop/SingHostTest.kt` — Exercise ownership, queued cancellation, account/clear/cache-hit lifecycle.
- `desktop/src/test/kotlin/com/musicglass/desktop/SingIntegrationTest.kt` — Test IPC, runtime clocks/toggles, eligibility and source transfers.
- `desktop/src/test/kotlin/com/musicglass/desktop/SingParityTest.kt` — Compare independent Android DSP oracle.
- `desktop/src/test/kotlin/com/musicglass/desktop/SingPipelineProbe.kt` — Compare actual model PCM and native speed/pitch through memory.
- `desktop/src/test/kotlin/com/musicglass/desktop/SingPlaybackTest.kt` — Check decoder/buffered-deck position and glide.
- `desktop/src/test/kotlin/com/musicglass/desktop/SingStoreTest.kt` — Test corruption, atomicity, LRU, resampling and ownership.
- `desktop/src/test/kotlin/com/musicglass/desktop/SingUiTest.kt` — Exercise actual offscreen actions and confirmation.
- `desktop/src/test/kotlin/com/musicglass/desktop/androidreference/AndroidSingDsp.kt` — Independent test-only Android DSP/FFT oracle.
- `desktop/src/test/kotlin/com/musicglass/desktop/ui/OffscreenGallery.kt` — Register Sing renderer.
- `desktop/src/test/kotlin/com/musicglass/desktop/ui/SingGallery.kt` — Render six states at two sizes.
- `docs/desktop/capability-matrix.md` — Record implemented Sing, 34 settings and 76 unfinished rows.
- `docs/desktop/parity-register.md` — Adapt three rows with measurements.
- `docs/desktop/phase2-briefs/README.md` — Record prepare-ahead choice after measurement in phase2 briefs.
- `docs/desktop/ported-files.json` — Watch 23 Sing pairs at read snapshot.
- `docs/desktop/recovery-audit-2026-11-11.md` — Mark R2.27 implemented headlessly.
- `docs/desktop/sbom.md` — Pin model/runtime/license and bundle evidence.
- `docs/desktop/sing-status.md` — Record implementation, evidence, measurements and per-file ledger.
- `docs/desktop/unfinished-acceptance.md` — Hold real hearing/screen/endpoint/installer checks.
- `docs/privacy.md` — Document local processing/scoped caches and no extra acquisition.
