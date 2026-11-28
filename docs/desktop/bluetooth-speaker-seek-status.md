# R1.13 Bluetooth speaker diagnosis · 14 November 2026

**Latest checkpoint:** after the owner disconnected/reconnected the Google Bluetooth speaker and left Riff closed, **two fresh muted tests pass, covering 12 seeks**, zero failures/errors/skips. The owner subsequently reported that the warning did not return in the app and playback is working fine. This closes the reported post-reconnect Bluetooth playback/seek check only; the intermittent startup failure has no identified production fix and broader R1.13 acceptance remains open.

**Earlier failure, still under investigation:** the exact `Headphones (Google speaker)` Bluetooth endpoint can fail while starting playback, before the new regression reaches its first seek. After the owner closed Riff, one fresh muted run passed all six seeks and the immediate fresh repeat failed initial startup. Closing Riff is not a reliable fix. The owner reports the warning after switching outputs and seeking; other apps play through this speaker normally. Choosing it explicitly in Riff instead of Follow Windows default did not help. This is reproducible in Riff's native backend, but no root cause or production repair is established. R1.13 and Steps 27–28 remain gated.

## Scope and retained changes

`desktop/src/test/kotlin/com/musicglass/desktop/NativeAudioIntegrationTest.kt` adds `mutedOutputSeeksResumeAtEachRequestedPosition`: real local FLAC, zero mixer volume, three target positions (4 s, 1 s, 8 s), both immediate and 1500 ms delayed decoder seeks, new timeline epochs, presented-content progress, playback intent, no faults and zero leaked handles/scheduling registrations. The optional `riff.test.outputDeviceId` selects a fixed endpoint; absent it, the test follows Windows default. Logs identify the friendly output name, not its opaque ID.

The same file corrects the compressed-gapless test's completion latch: a temporary buffering pause on the final track previously counted as end-of-queue. A diagnostic reproduced that premature latch with buffering=true and only 590232 / 637336 / 685464 frames submitted, before the expected 802430 frames. The latch now requires a non-buffering stopped state. Exact 1604860-sample comparison, 1e-5 maximum PCM error, 20-second bound, fault and leak assertions remain intact. The README's known-flake exception is retired for this case; future failures require investigation.

No production code is retained from the investigation. No new host, library, account operation, app window, driver/service change or agent-driven device selection was used. Only the selected output ID and numeric volume were read from saved settings/session state; session volume was 1.0. Opaque IDs and raw account/session data are excluded from this report. The running app's DLL lock was respected: trial builds used isolated ignored artifact directories.

## Results

All paths below are relative to `artifacts/desktop/r1-13-speaker-seek-20261114/` (ignored local evidence).

| Check | Result | Evidence |
|---|---|---|
| Muted real/delayed seeks, Windows default | 1 test pass; six seeks pass; actual output **Speakers (Realtek(R) Audio)** | seek-delayed.log/xml |
| Exact fixed Google Bluetooth endpoint, muted | 1 test fail during initial playback, before any seek; Audio endpoint state change failed | bluetooth-target-first.log/xml |
| Original full muted native suite with new seek test | 32 pass / 1 fail, zero errors/skips; gapless completion latch failed | native-background.log and native-background/TEST-*.xml |
| Gapless isolated rerun and diagnostic | Both fail before harness correction; buffering observation establishes premature completion | gapless-alone.log/xml; gapless-buffering-diagnostic.log/xml |
| Corrected gapless alone | 1 pass, zero failures/errors/skips | gapless-fixed.log/xml |
| Full corrected nativeBackgroundTest | **33 tests / two suites pass**, zero failures/errors/skips; Windows-default Realtek; audible loopback excluded | native-background-fixed-harness.log, .json and directory |
| Corrected gapless fresh repeat | 1 pass, zero failures/errors/skips | gapless-fixed-repeat-1.log/xml |
| Second repeat command | UP-TO-DATE; cached result, no additional fresh pass claimed | gapless-fixed-repeat-2.log/xml |
| Owner-approved audible diagnostic | **Fail at initial sink start**, 5120 frames queued; no successful presentation established | audible-result.txt; BluetoothAudibleProbe.java |
| Final desktop lane | **PASS_LOCAL: 1055 tests / 210 suites**, zero failures/skips; compile and provider-jvm pass | artifacts/quality/lanes/r1-13-speaker-seek/lane-summary.json; desktop-lane.log |

The one approved audible diagnostic used the existing local reference recording at 2% digital gain, a maximum 240000 frames (five seconds), no capture/recording and no window. It targeted the Google speaker directly and failed with `java.io.IOException: Audio endpoint state change failed` in `NativeAudio.sinkPlaying`. It was not repeated. Queuing 5120 frames does not prove sound reached the speaker, and no listening pass is claimed.

## Rejected compatibility trials

Each isolated trial failed the same exact-Bluetooth initial-start case (one test, one failure, no errors/skips); all were removed:

1. Initialize and restore the Riff stream gain to unity before Start, while decoded PCM remains muted: bluetooth-stream-volume-isolated.log/xml, rejected-stream-volume.cpp.txt.
2. Explicit IAudioClient2 AudioCategory_Media client properties: bluetooth-media-category.log/xml, rejected-media-category.cpp.txt.
3. WAVEFORMATEXTENSIBLE with the same 48 kHz stereo float format and explicit left/right mask: bluetooth-extensible.log/xml, rejected-extensible.cpp.txt.

No buffer, deadline, underrun or PCM assertion was weakened. Restored native source SHA-256 is **62acf060808e868c66819284fc0cfb59654f2215f8bd7292c61d166752d58f37**; unchanged main DLL SHA-256 is **9a5c752da3f42d78e498e8551aec6838e90251c1bc99bc086af4459197108762**. The desktop lane reports the existing advisory source drift in two ArtworkMath watched pairs out of 310; this diagnostic does not port Android source or close a parity row.

## Acceptance and next owner action

Earlier unnamed alternate-output passes in [the original diagnostic](r1-13-native-diagnostic-2026-11-14.md) cannot establish Bluetooth support: those runs did not capture endpoint names, whereas this checkpoint's successful default tests explicitly report Realtek. The fixed Bluetooth endpoint remains a genuine failing case even though other apps work.

After three unsuccessful repair approaches and the approved single audible comparison, the owner's stop rule applies. Recommended next isolation: the owner closes Riff fully and reports when it is closed, then a fresh-process muted fixed-Bluetooth comparison can check whether the failure persists without the running Riff client. The agent did not close or activate the app. Broader audible tests need separate approval. R1.13's supervised transitions/headset/mixer/communications, queue-edit soak, recorded/loopback/JFR and long reliability obligations remain open; none is replaced by the passing Realtek suite or desktop lane.

## Owner-closed-app comparison · 14 November 2026

The owner reported Riff closed. The agent did not activate or close any window. After the first comparison, a read-only process-name check found zero Riff-named processes and the unchanged native DLL permitted an exclusive read, confirming its earlier lock was gone. Two fresh Gradle test-worker runs used the same selected Google Bluetooth endpoint and original DLL, with task up-to-date reuse explicitly disabled:

| Run | Pass / fail / error / skip | Observation |
|---|---|---|
| bluetooth-riff-closed.log/xml | 1 / 0 / 0 / 0 | Google speaker startup and all six seeks pass (4 s, 1 s, 8 s with both 0 ms and 1500 ms decoder delay) |
| bluetooth-riff-closed-repeat.log/xml | 0 / 1 / 0 / 0 | Same Google speaker fails initial startup before the first seek; sinkPlaying reports Audio endpoint state change failed |

Both logs/XML and bluetooth-riff-closed-summary.json are in the existing evidence directory. These were muted tests only; the single audible permission was not reused. Production source SHA-256 remains 62acf060808e868c66819284fc0cfb59654f2215f8bd7292c61d166752d58f37; native DLL remains 9a5c752da3f42d78e498e8551aec6838e90251c1bc99bc086af4459197108762. No source, assertion, deadline or device setting changed. The passing run proves the exact Bluetooth endpoint can execute these seeks; the failed repeat prevents acceptance and does not identify a concurrency or driver root cause. This is an intermittent startup failure even without the running Riff client.

This follow-up changes documentation only. The last desktop lane receipt remains PASS_LOCAL, 1055 tests / 210 suites at the unchanged test/production source committed in 594ac359; it was not rerun or counted as new evidence. No new broad native-suite pass is claimed. R1.13 and Steps 27–28 remain open.

**Next owner isolation recommended:** disconnect and reconnect the Bluetooth speaker through Windows, leave Riff closed, and report ready for another muted exact-output comparison. This changes external Bluetooth state, so the agent has not performed it. The earlier three unsuccessful repair approaches remain removed; no speculative production repair is retained. This recommendation supersedes the close-app action above.

## Owner-reconnected Bluetooth comparison · 14 November 2026

The owner reported ready after disconnecting/reconnecting the Bluetooth speaker and leaving Riff closed. The agent did not change Windows settings or activate a window. A read-only process-name check found zero Riff-named processes. The two fresh test-worker runs below both log the exact fixed `Headphones (Google speaker)` endpoint; up-to-date reuse is explicitly disabled for nativeBackgroundTest.

| Run | Pass / fail / error / skip | Observation |
|---|---|---|
| bluetooth-reconnected.log/xml | 1 / 0 / 0 / 0 | Startup plus six seeks pass: 4 s, 1 s and 8 s with both immediate and 1500 ms delayed decoder seeks |
| bluetooth-reconnected-repeat.log/xml | 1 / 0 / 0 / 0 | Fresh repeat passes the same startup and six seeks |

Evidence is preserved in the existing ignored directory, including bluetooth-reconnected-summary.json. Total: **two tests pass, zero failures/errors/skips, 12 seek cases**. Timeline epoch, presented progress, playing intent, fault and handle/scheduling cleanup assertions remain unchanged. The tests submit muted decoded PCM only; the previous single audible permission was not reused.

Production source/DLL are unchanged (the hashes above still match). No engine repair, assertion relaxation, new dependency, host, account operation, app window or system service/driver change is retained. Both passes followed the owner's reconnect, but this observation does not prove a driver cause, a permanent workaround or end-to-end app recovery. The earlier pass/fail comparison remains preserved. This documentation-only follow-up reuses the prior unchanged-source desktop lane receipt of 1055 tests / 210 suites PASS_LOCAL; it is not a new lane or full native-suite run.

**Next owner screen/listening check:** reopen Riff, select the Google speaker explicitly, play a song and seek forward/backward, then report whether the warning returns. This is an owner action; the agent has not opened the app or played sound. R1.13 and Steps 27–28 remain gated pending app/hardware/listening and the remaining recorded/soak evidence. This supersedes the reconnect request above.

## Owner playback confirmation · 14 November 2026

After the requested app playback/seek check, the owner reported “no the warning isnt there”, then “its working fine” after being asked to continue listening through track changes and seeks. Record the reported Bluetooth playback/seek symptom as **owner check passed after reconnect**. No duration, precise transition count, reconnect/mute/communications matrix, recording, loopback/JFR or soak measurement was supplied; none is inferred from this confirmation. The earlier intermittent native failures remain preserved and no root-cause repair is claimed.

No new agent audio/window/account operation, code change or automated test was needed for this documentation-only confirmation. Existing receipts remain two fresh muted exact-Bluetooth tests / 12 seeks passed and the prior unchanged-source desktop lane 1055 tests / 210 suites PASS_LOCAL. R1.13 and Task 2.16 remain open for their broader hardware/listening/recorded/reliability requirements; Steps 27–28 are not started. This completes the specific owner playback check requested above.
