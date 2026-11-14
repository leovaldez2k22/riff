# R1.13 muted native diagnostic · 14 November 2026

**Update after owner output change: all three isolated checks and the full 32-test muted native-background suite pass on the selected output.** The previous output/configuration failure has no identified root-cause fix. No engine change is retained. The owner ran nativeBackgroundTest and supplied its console output, then explicitly authorized the three isolated muted reruns and investigation. No app window, audible output, real account, new host/library, system-audio restart or output-device selection was performed by the agent. Work stayed in the desktop worktree on desktop/foundation, starting at 277f68b1f6b8f24f5aa31a61ef7015af0c04db71.

## Results and scope

| Run | Result | Evidence |
|---|---|---|
| Owner nativeBackgroundTest | 32 tests: 29 pass, three fail, zero errors/skips | artifacts/desktop/r1-13-native-failed-20261114/console.log, original TEST-*.xml, summary.json |
| Isolated producer-stall test, original source | One fail: five-second endpoint start timeout | alone-realPlaybackCoversABoundedProducerSchedulingStallWithoutInsertedSilence/ |
| Isolated compressed gapless queue | One pass, zero failures/errors/skips; matches README's known-flake rule | alone-realCompressedGaplessQueueHasExactlyTheDecodedFramesAndNoInsertedPcm/ |
| Isolated partial batches, original source | One fail: 12000 underrun frames | alone-partialProducerBatchesDoNotInsertSilenceAheadOfAnAlreadyBufferedEndpoint/ |
| Instrumented native state | Both failures repeat; status S_OK, phase Start, inactive, 5120 written/read, zero presented/padding; partial-batch producer gaps exceed its current headroom | diagnostic-*/ and phase-*/ |
| Production MMCSS registration in the direct-output test | Partial-batch failure persists; this trial is removed | phase-partialProducerBatchesDoNotInsertSilenceAheadOfAnAlreadyBufferedEndpoint/ |
| Full-start-buffer policy plus explicit drained-source path | Real producer-stall test still fails inside Start with 12288 written / 12000 read; this entire trial is removed | fixed-realPlaybackCoversABoundedProducerSchedulingStallWithoutInsertedSilence/, rejected-full-priming/ |
| STA owner plus COM-dispatch wait | Both original tests still fail; this trial is removed | sta-*/ and rejected-sta/ |

All relative evidence paths in this report are under artifacts/desktop/r1-13-native-failed-20261114 unless stated otherwise. The original source/test/DLL are retained in before-diagnostics/. The temporary observations were not acceptance gates. No assertions, zero-underrun requirement, state-change deadline, buffer capacity or timing thresholds were relaxed.

## What the observations establish

The typed AudioDeviceLostException alone did not establish unplugging or driver failure. The instrumented native state showed S_OK while the render thread remained inside IAudioClient::Start until the five-second caller deadline. The first priming observation misleadingly suggested filling the endpoint was the solution: the first 5120-frame attempt timed out; subsequent 12000/16800-frame attempts took 3/8 ms. Reversing the order against the preserved original DLL disproved that explanation: **the first 12000-frame attempt still timed out (5011 ms), then 5120, 12000 and 16800 took 6, 13 and 14 ms**. These are local startup-order observations, not an identified root cause or a universal driver claim. The instrumented partial-batch case recorded 12000 zero frames and a roughly 277–280 ms producer gap; increasing the buffer or excluding those zeros would conceal the failure rather than explain it.

Primary API references used while forming the unsuccessful hypotheses: [IAudioClient::Start](https://learn.microsoft.com/en-us/windows/win32/api/audioclient/nf-audioclient-iaudioclient-start) describes priming with real data; [IAudioClient](https://learn.microsoft.com/en-us/windows/win32/api/audioclient/nn-audioclient-iaudioclient) includes the Windows 8 first-use STA warning; [CoWaitForMultipleHandles](https://learn.microsoft.com/en-us/windows/win32/api/combaseapi/nf-combaseapi-cowaitformultiplehandles) documents COM dispatch during STA waits. Neither buffer-fill nor COM-apartment hypotheses is accepted as the fix on this machine.

## Retained state and next gate

All production and test experiments are restored to the committed baseline. There is no speculative startup, buffer, EOF-padding, scheduling or COM-threading change in the retained source. The temporary diagnostic tests and init scripts stay only in ignored local artifacts. The baseline DLL is rebuilt and fresh decode-only validation is recorded below. The previously passing desktop lane at 277f68b remains 1055 tests / 210 suites with zero failures/skips; it does not certify these real-device failures.

The owner's standing stop rule applies after the three unsuccessful repair approaches. At that checkpoint, the recommended next isolation was an owner-selected alternate Windows output. **The owner subsequently reported ready; the completed comparison is recorded below.** No automatic service restart, driver change, system setting change, app window or audible test is authorized. R1.13 remains open. Steps 27–28 still require its remaining evidence unless separately authorized; long reliability work needs its own isolated run. Screen/listening, recorded/loopback/JFR, queue-edit and eight-hour obligations remain distinct. This report does not mark PLAN 2.16 or R1.13 done.


## Restored-source verification

Fresh nativeCodecTest: **11 tests / two suites pass**, zero failures/errors/skips (restored-codec-fresh.json/log in the evidence directory). Restored native source SHA-256 **62acf060808e868c66819284fc0cfb59654f2215f8bd7292c61d166752d58f37** exactly matches the Step 26 baseline. The freshly rebuilt, tested DLL SHA-256 is **9a5c752da3f42d78e498e8551aec6838e90251c1bc99bc086af4459197108762**; its bytes differ from the preserved original DLL (45b4845529e3345bdfe6cdb35fdc14e3fe6e5f982ebbf17cc132d0657d988b3a), so no binary-identical rebuild claim is made. Both the original DLL and original-source rebuild receipt are retained. The first restoration command reused Gradle's prior codec result; the subsequent run explicitly disabled that task's up-to-date reuse and executed all eleven cases freshly. No additional desktop lane was needed for this documentation-only checkpoint: all engine/test sources are restored and the existing baseline lane remains 1055 / 210 PASS_LOCAL. No full native-background pass or R1.13 completion is claimed.

At the original failed-output checkpoint, only four documentation files were retained: this report (evidence and rejected hypotheses), unfinished-acceptance.md (open gate and next device check), recovery-audit-2026-11-11.md (R1.13 still open) and PLAN.md (unchecked Task 2.16 native checkpoint). No production/test source is changed. The subsequent alternate-output checkpoint also updates phase-7-status.md.


## Alternate-output follow-up · 14 November 2026

After the owner reported ready with the selected alternate Windows output, the original three tests pass individually: **three pass, zero failures/errors/skips**. The unchanged-source rebuilt DLL then passes the complete **nativeBackgroundTest: 32 tests / two suites, zero failures/errors/skips**, with the audible loopback case still excluded. Evidence: artifacts/desktop/r1-13-alternate-output-20261114/isolated-summary.json, full-native-summary.json, full-native-background.log and per-run JUnit files. The isolated real-source producer test measured a 180 ms injected stall, 12000-frame endpoint capacity, **zero underruns** and **25 ms pause response**, preserving the existing bounds; producer-stall-isolated.json records it.

To control for the rebuild, both hardware cases were also repeated with the exact original DLL (SHA-256 45b4845529e3345bdfe6cdb35fdc14e3fe6e5f982ebbf17cc132d0657d988b3a). **Both pass.** Its compressed-gapless memory-output case failed once with the documented frame-count flake and then passed its isolated retry; both receipts are retained in original-dll-summary.json and original-dll-*/. The current rebuilt-DLL full suite had no failure or flake rerun.

Failures did not reproduce after the owner's output change, including with the original DLL. This points toward the previous output/environment/configuration path as the next isolation target; it does **not** establish a specific driver cause, a universal repair or support across every endpoint. No device names/IDs were collected, no system service was restarted, and no system output or app window was changed by the agent. Production/test source remains unchanged. The selected-output muted native component is now verified; **R1.13 remains open** for supervised listening, headset/mixer/communications checks, recorded/loopback/JFR, queue-edit and long reliability evidence. Do not treat these 32 tests as audible or eight-hour acceptance.

## Bluetooth scope correction · 14 November 2026

[The later fixed-Bluetooth diagnosis](bluetooth-speaker-seek-status.md) supersedes any inference that these unnamed alternate-output passes establish Bluetooth support. The current default tests log **Realtek** and pass all 33 muted native tests, including the new seek regression. The exact Google Bluetooth endpoint fails initial startup before seek, also in one separately approved quiet diagnostic. Three compatibility trials were removed; production source/DLL remain unchanged. The compressed-gapless flake was traced to premature completion during final-track buffering and corrected in the test latch; strict PCM/frame/timeout assertions remain intact, with corrected isolated/full/fresh-repeat passes. R1.13 remains open. The earlier no-audible-test statements describe their historical checkpoints only; the later permission covered one local-recording test at 2% gain, at most five seconds, with no loopback capture or window.
