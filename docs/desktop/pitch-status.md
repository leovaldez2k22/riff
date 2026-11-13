# Session-only pitch · R2.20 / Step 26

Implementation 14 November 2026. The owner explicitly authorized Step 26 headlessly after Step 25 completed at b9064aec5514e5ac721bc88c452ceb8bc7812b33. R1.13, real windows/sound/headset/Windows mixer and endpoint acceptance remain held. Steps 27–28 are not authorized by that exception.

Read the shared README and Step 26 brief, PLAN 12.14, Android Phase 5c/Q23 decision and implementation log, PitchControl.kt, PlaybackSpeed.kt, the PhaseFiveTest pitch case, MusicPlaybackService parameter/transition handling and Crossfade tail parameter/sync code at 60786c935060f8bc491a386bd250d20e6275f2fc. Named desktop files still exist: SoundTouch 2.4.1 was tempo-only and neutral bypassed. SongKey.kt estimates musical keys; it contains no pitch-control processor to port, so its already-adapted R2.25 row remains unchanged. No app/ edit or new dependency/host/account operation. Desktop Cast and edition switching are excluded/not applicable under D9/D13. The capability matrix's stale 28-settings count is corrected to the existing 32; pitch adds no persisted setting.

The source rules are whole −6..+6 semitones and 2^(n/12), songs only, session-only reset, episode/live neutral, and one speed/pitch pair reapplied across playback. Protocol 2.19 extends source preparation and per-entry parameter messages with bounded pitch; old workers fail handshake. A source's pair is stored atomically and the existing off-thread deck-swap path handles a live parameter change; each deck owns its processor through a blend and content clocks depend only on speed. Temporary desktop render envelopes do not change the requested pitch. Android's duplicate-player tail speed correction is unnecessary on the desktop shared clock. Neutral bypass returns the original decoder, without SoundTouch or PCM changes.

Desktop retains its existing four-hour SoundTouch ceiling; the controls explain the unavailable pitch path. Pitch state is absent from settings, durable playback and portable backups; process restoration explicitly resets it to zero, while worker recovery/seek/selection within a session carries the song choice. The actual speed panel contains a pitch stepper with disabled bounds and one-tap Reset; episodes/live show the reason instead of an ineffective control.

Validation: the first compile found an unavailable Material 3 button reference; the control now uses the existing Riff primitive, with no dependency added. The next compile found a syntax error in the new offscreen helper, which was fixed. Neither failed compile ran tests. The first compiled focused batch had **79 tests / 14 suites: 76 pass, three fail**, zero errors/skips (artifacts/desktop/r2-20-focused-before-fixes.json/log). All three failures reproduced individually: PhaseOneProtocolSafetyTest's manually encoded invalid-rate frames lacked the new pitch field; RouteContractTest still pinned minor 18; the new PitchHostTest incorrectly expected already-prepared sources to be resent on a parameter change. The fixtures now follow protocol 2.19; the host test checks live parameter updates and a fourth, newly requested song carrying the current pair, while episode/live sources remain at zero. All three repaired suites pass together (r2-20-fixed-three.log). No accepted flake or production guard relaxed.

**nativeCodecTest: 11 tests / two suites pass**, zero failures/errors/skips (artifacts/desktop/r2-20-codec.json/log). This reruns every existing codec/export/route-ABI case and adds three pitch tests. Six mathematical tone cases at −6/0/+6 semitones and 1x/1.5x have exact expected lengths (288000 / 192000 frames); maximum absolute FFT frequency error **0.17754 cents**, below the three-cent bound (artifacts/desktop/r2-20-tones.json). Neutral real FLAC decoding is Float32 bit-exact without allocating SoundTouch. Seeking clears old processed samples. Real native SoundTouch decks with independent speed/pitch pairs blend through TestPcmOutput, retain ownership through transition and close all decoder/sink/tempo handles. No endpoint is opened. Native DLL SHA-256 **45b4845529e3345bdfe6cdb35fdc14e3fe6e5f982ebbf17cc132d0657d988b3a**; native source SHA-256 **62acf060808e868c66819284fc0cfb59654f2215f8bd7292c61d166752d58f37**.

**Ten offscreen PNGs, zero windows**: neutral/up/down/episode/live at 800×600 and 1280×800, artifacts/desktop/gallery/r2-20-pitch and r2-20-gallery.log. Inspected shifted and unsupported-track renders; the interaction test exercises both disabled bounds and one-tap reset. Physical checks remain in unfinished-acceptance.md; headless math/native memory output cannot establish audible quality. The final complete focused set passes **79 tests / 14 suites, zero failures/errors/skips** (artifacts/desktop/r2-20-focused-final.json/log). Final desktop lane **PASS_LOCAL: 1055 tests / 210 suites, zero failures/errors/skips**, compile and provider-jvm pass (artifacts/quality/lanes/r2-20-desktop-final/lane-summary.json and artifacts/desktop/r2-20-lane-final.log). Source drift remains advisory: the two existing ArtworkMath pairs among 310 watched pairs. Parity coverage passes: 290 Android files, zero missing rows, 80 unfinished rows. README rule 9 is complete: PLAN 12.14 and the recovery row are marked implemented, PitchControl adapted and physical acceptance retained. The native source/DLL still match the passing receipt exactly. Steps 27–28 are not started.


## File-by-file changes

| File | Change |
|---|---|
| `PLAN.md` | Describe session-only pitch, source/platform adaptations and retained listening gates. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AudioContract.kt` | Bump protocol to 2.19 and add bounded pitch to source and parameter messages. |
| `desktop/src/main/kotlin/com/musicglass/desktop/AudioIpcTransport.kt` | Encode/decode whole-semitone pitch together with speed in all three frames. |
| `desktop/src/main/kotlin/com/musicglass/desktop/BufferedAudioDeck.kt` | Retain the actual decoder pitch for each independently owned deck. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopAudioRuntime.kt` | Forward paired parameters and expose an explicit pitch-processing test seam. |
| `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDualDeckMixer.kt` | Store source pairs atomically and preserve independent deck pitch across live swaps and blends. |
| `desktop/src/main/kotlin/com/musicglass/desktop/NativeAudio.kt` | Extend tempo JNI with pitch and expose decoder pitch metadata. |
| `desktop/src/main/kotlin/com/musicglass/desktop/PlaybackPitch.kt` | Adapt Android ratios, labels, eligibility and exact neutral bypass. |
| `desktop/src/main/kotlin/com/musicglass/desktop/PlaybackSpeedControls.kt` | Place a bounded pitch stepper/reset under speed and show shifted pitch in the chip. |
| `desktop/src/main/kotlin/com/musicglass/desktop/TempoDecoder.kt` | Own independent speed/pitch processing while preserving speed-only content time and seek clearing. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt` | Prepare consistent parameter pairs and explicitly reset pitch on process restoration. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/HostSnapshot.kt` | Add a session-only song-pitch field and typed guarded command. |
| `desktop/src/main/kotlin/com/musicglass/desktop/host/PlaybackController.kt` | Apply pitch without persisting it and preserve it when speed changes. |
| `desktop/src/test/kotlin/com/musicglass/desktop/CodecAcceptanceTest.kt` | Measure FFT tones, exact real neutral PCM, seek reset and actual native memory-output blend ownership. |
| `desktop/src/test/kotlin/com/musicglass/desktop/PhaseOneProtocolSafetyTest.kt` | Update build and hand-built rate frames to protocol 2.19 without relaxing malformed-input bounds. |
| `desktop/src/test/kotlin/com/musicglass/desktop/PitchContractTest.kt` | Adapt Android pitch fixtures and test wire bounds, unsupported worker sources and exact bypass. |
| `desktop/src/test/kotlin/com/musicglass/desktop/PitchHostTest.kt` | Exercise live pairs, newly prepared sources, seek/selection/unsupported kinds and restart reset with fakes. |
| `desktop/src/test/kotlin/com/musicglass/desktop/PitchUiTest.kt` | Exercise actual stepper limits/reset and unsupported-track text offscreen. |
| `desktop/src/test/kotlin/com/musicglass/desktop/RouteContractTest.kt` | Pin the current minor protocol while retaining all route frame/lifecycle checks. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/OffscreenGallery.kt` | Register the isolated pitch gallery. |
| `desktop/src/test/kotlin/com/musicglass/desktop/ui/PitchGallery.kt` | Render five pitch/availability states at two sizes without windows. |
| `docs/desktop/capability-matrix.md` | Record independent pitch, 80 unfinished parity rows and the existing 32 persisted fields. |
| `docs/desktop/output-resume-status.md` | Record the subsequent Step 26 authorization after the Step 25 commit. |
| `docs/desktop/parity-register.md` | Close PitchControl as adapted; SongKey remains the separate completed key estimator. |
| `docs/desktop/phase2-briefs/26-R2.20-pitch.md` | Record the headless start exception with all listening/endpoint/screen checks held. |
| `docs/desktop/phase2-briefs/README.md` | Record that Step 26 may start after Step 25; Steps 27–28 still wait for R1.13. |
| `docs/desktop/pitch-status.md` | Record sources, adaptations, failures/fixes, receipts and every changed file. |
| `docs/desktop/ported-files.json` | Watch eight pitch-related source/test adaptations at the Android commit read. |
| `docs/desktop/recovery-audit-2026-11-11.md` | Record Step 26 implementation/evidence and the specific prerequisite exception. |
| `docs/desktop/sbom.md` | Record reuse of pinned SoundTouch 2.4.1 without any new artifact or host. |
| `docs/desktop/unfinished-acceptance.md` | Retain real shifted-blend, screen, endpoint and R1.13 listening acceptance. |
| `native/riff-audio/README.md` | Document independent tempo/pitch, exact bypass and no-endpoint test scope. |
| `native/riff-audio/riff_audio.cpp` | Validate the pitch range and configure SoundTouch tempo and pitch independently. |
