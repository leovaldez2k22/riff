# R1.13 muted native diagnostic · 14 November 2026

**Open: two repeatable native failures; no engine fix accepted.** The owner ran nativeBackgroundTest and supplied its console output, then explicitly authorized the three isolated muted reruns and investigation. No app window, audible output, real account, new host/library, system-audio restart or output-device selection was performed by the agent. Work stayed in the desktop worktree on desktop/foundation, starting at 277f68b1f6b8f24f5aa31a61ef7015af0c04db71.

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

The owner's standing stop rule applies after the three unsuccessful repair approaches. Recommended next isolation: have the owner select another available Windows output (a wired/USB headset if available), then authorize/confirm the same isolated muted checks on that endpoint. No automatic service restart, driver change, system setting change, app window or audible test is authorized. R1.13 remains open; postpone its long reliability run and Steps 27–28 unless separately authorized. Screen/listening, recorded/loopback/JFR, queue-edit and eight-hour obligations remain distinct. This report does not mark PLAN 2.16 or R1.13 done.


## Restored-source verification

Fresh nativeCodecTest: **11 tests / two suites pass**, zero failures/errors/skips (restored-codec-fresh.json/log in the evidence directory). Restored native source SHA-256 **62acf060808e868c66819284fc0cfb59654f2215f8bd7292c61d166752d58f37** exactly matches the Step 26 baseline. The freshly rebuilt, tested DLL SHA-256 is **9a5c752da3f42d78e498e8551aec6838e90251c1bc99bc086af4459197108762**; its bytes differ from the preserved original DLL (45b4845529e3345bdfe6cdb35fdc14e3fe6e5f982ebbf17cc132d0657d988b3a), so no binary-identical rebuild claim is made. Both the original DLL and original-source rebuild receipt are retained. The first restoration command reused Gradle's prior codec result; the subsequent run explicitly disabled that task's up-to-date reuse and executed all eleven cases freshly. No additional desktop lane was needed for this documentation-only checkpoint: all engine/test sources are restored and the existing baseline lane remains 1055 / 210 PASS_LOCAL. No full native-background pass or R1.13 completion is claimed.

Only four documentation files are retained: this report (evidence and rejected hypotheses), unfinished-acceptance.md (open gate and next device check), recovery-audit-2026-11-11.md (R1.13 still open) and PLAN.md (unchecked Task 2.16 native checkpoint). No production/test source is changed.
