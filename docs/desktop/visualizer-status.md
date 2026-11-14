# Visualizer · R2.22 / Step 27

Implementation 14 November 2026 under the owner's explicit request to continue the remaining steps headlessly while R1.13 stays on hold. This waives only Steps 27–28's start prerequisite; no real screen, speaker, endpoint, listening or long-soak acceptance is claimed. No Android file, native audio code, dependency, network host or account operation changed.

Read the shared briefs README, Step 27, PLAN 12.12, shipped Android Visualizer.kt, the two visualizer cases in PhaseFiveTest.kt and Phase 5a/Q10 implementation rules. All named desktop files existed except the already-documented DesktopFFT.kt: reuse automix/BeatTracker.kt's fft instead. Android's later Appearance placement is also available in desktop Settings → Appearance, alongside a direct Now Playing Show/Hide menu item. The Android snapshot is 406ddf2c7f2777e6805cdebc6b28b4aefe4b89aa; five file-pair watches were added.

## Audio and lifecycle

Off by default, with one durable preference (33 settings total). Desktop deliberately taps accepted stereo Float32 output **after both decks mix, DSP and volume**, unlike Android's main-player-only tap. Partial output writes feed only accepted frames. The tap reads audio without modifying it and downmixes into a 2048-sample ring allocated before use. The mixer performs no allocation, FFT, event creation or blocking lock for this feature. A bounded seqlock snapshot drops torn/stale copies rather than making the audio writer wait; stopping retires the ring.

A separate low-priority worker uses the existing 1024-point FFT with the Android symmetric Hann window, 24 logarithmic bands from 40 Hz to 16 kHz, −60..0 dB mapping and .85 decay without new audio. Fixed-delay 34 ms frames enforce at most 30 pictures/s (Android's nominal 33 ms can slightly exceed that cap). No microphone or loopback capture. Buffers/FFT arrays exist only while enabled and visible. Paused/buffering audio falls naturally; hidden/minimized/disposed Now Playing and reduced motion stop the tap and scheduled frames. Reduced motion draws Android's deterministic still picture without acquiring audio.

Protocol 2.20 adds a generation-fenced visibility command and fixed 24-bar frame (125 bytes including framing). Worker delivery is latest-only, separate from reliable audio events. Hidden/stale frames are dropped; the bridge clears displayed state on disable/restart and replays current visibility after handshake. The UI subscribes separately from HostSnapshot, keeping 30 Hz frames out of durable/whole-shell state. Old workers fail handshake.

## Checks and limits

Focused final set: **34 tests / six suites pass**, zero failures/errors/skips: VisualizerTest, VisualizerUiTest, SteadyRenderAllocationTest, SettingsStoreTest, RouteContractTest and PhaseOneProtocolSafetyTest. The mixer test captures actual output with partial writes and verifies both bit-identical audio on/off and exact mono agreement with the accepted post-DSP output. Android tone/silence/tap rules, ring wrapping/retirement, zero warmed tap allocations, Task 7.5 component counters, capped frames/decay, hidden/stale-generation shutdown, bounded IPC, handshake replay, persistence and actual offscreen menu/visibility/reduced-motion/disposal interactions pass. This is component allocation evidence, not full mixer JFR.

Two new test failures were investigated separately: the UI label assertion had a Windows-encoded middle dot (isolated UI retry failed), corrected to an explicit Unicode escape; the memory sink exposed submitted PCM as presented before Play, making startup timing unreliable, corrected to separate presentation from submission. The initial combined run had 32 passes / two failures; the final set has 34 passes. No production audio assertion or timeout was relaxed and no new flake exception was added. Initial compile errors from a duplicate generated token and local test-function syntax were corrected. Existing shared RiffVisualizer tokens are reused unchanged.

**Four offscreen PNGs / zero windows**, bars/still at 800×600 and 1280×800; images inspected. Receipt artifacts/desktop/gallery/r2-22-visualizer/manifest.json, rendered through ImageComposeScene. The task's relative output initially landed under desktop/artifacts; the complete gallery and manifest were copied to the canonical root artifact directory without altering images.

Focused receipts: artifacts/desktop/r2-22-visualizer/focused.json and TEST-*.xml; artifacts/desktop/step27-focused-verified.log. Initial/isolated failure evidence remains in step27-focused-final.log and step27-ui-alone.log/xml; the separate mixer retry passed. Gallery log: artifacts/desktop/step27-gallery.log. Final desktop lane **PASS_LOCAL: 1065 tests / 212 suites**, zero failures/skips; compile and provider-jvm pass. Receipt artifacts/quality/lanes/r2-22-desktop-final/lane-summary.json; artifacts/desktop/step27-lane.log. Existing source-drift warning is advisory: two ArtworkMath pairs among 315 watched pairs. Register coverage passes: 290 files, zero missing rows, 79 unfinished rows. PLAN 12.12 and recovery R2.22 are marked implemented with owner holds retained.

R1.13 and owner screen/playback checks remain in unfinished-acceptance.md. Step 28 owner approved bundling Android's verified vocal-removal model; its real-time/preparation choice still requires measurement and the owner's decision. No Sing implementation belongs to this commit.

## Files

| File | Change |
|---|---|
| `PLAN.md` | Correct the nonexistent FFT file, describe implemented visualizer rules and preserve owner acceptance. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AudioContract.kt` | Version 2.20 and bounded visibility/frame types. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AudioIpcTransport.kt` | Encode/decode generation-fenced visibility and fixed-size 24-bar frames. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AudioWorkerMain.kt` | Conflate spectrum delivery separately from reliable playback events and drop hidden/stale frames. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAudioBridge.kt` | Expose separate live frames, reject late generations, replay visibility after handshake/restart. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAudioRuntime.kt` | Own the spectrum worker and forward visibility commands with deterministic teardown. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDualDeckMixer.kt` | Pass accepted post-DSP output into the passive ring and retire it on close. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopVisualizer.kt` | Nonblocking preallocated mono ring, shared FFT band rules and capped off-thread lifecycle. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` | Durable preference and typed Show/Hide command, separate from live frames. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/SettingsStore.kt` | Default-off preference serialization, restoration and snapshot conversion. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/ShellCommands.kt` | Apply visualizer preference through the host actor. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/NowPlayingStage.kt` | Show/Hide actions and strip placement above the timeline. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/SettingsStage.kt` | Expose the preference under Appearance. |
| `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/VisualizerStrip.kt` | Visible-only subscription/lifecycle, 24 bars and reduced-motion still. |
| `desktop/src/test/kotlin/com/musicglass/desktop/PhaseOneProtocolSafetyTest.kt` | Require 2.20 and reject the previous protocol. |
| `desktop/src/test/kotlin/com/musicglass/desktop/RouteContractTest.kt` | Keep route round-trip coverage aligned with the new protocol. |
| `desktop/src/test/kotlin/com/musicglass/desktop/SettingsStoreTest.kt` | Exercise all 33 settings, including visualizer restart persistence. |
| `desktop/src/test/kotlin/com/musicglass/desktop/VisualizerTest.kt` | Android math/tap cases plus PCM identity, partial writes, zero allocations, lifecycle and IPC fencing. |
| `desktop/src/test/kotlin/com/musicglass/desktop/VisualizerUiTest.kt` | Click actual menu and verify hidden/reduced/disposed lifecycle offscreen. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/OffscreenGallery.kt` | Register a standalone headless visualizer section. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/VisualizerGallery.kt` | Render bars and still at two viewport sizes. |
| `docs/desktop/capability-matrix.md` | Publish implemented visualizer capability, 33 settings and remaining screen/listening gates. |
| `docs/desktop/parity-register.md` | Adapt the Visualizer.kt row and document post-mix desktop behavior. |
| `docs/desktop/phase2-briefs/README.md` | Record owner headless authorization for the remaining steps and approved Sing model bundling. |
| `docs/desktop/ported-files.json` | Watch five Android-to-desktop visualizer/test adaptations. |
| `docs/desktop/unfinished-acceptance.md` | Retain visualizer real-screen/playback/listening acceptance. |
| `docs/desktop/recovery-audit-2026-11-11.md` | Record Step 27 implementation and the limited owner exception. |
| `docs/desktop/visualizer-status.md` | Record source, implementation, per-file changes, verification and limits. |
