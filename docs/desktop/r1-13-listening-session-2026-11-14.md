# R1.13 supervised listening session · 14 November 2026

**In progress; basic playback reported fine, intermittent seek failure deferred by the owner.** Owner requested completing the R1.13 listening tests and selected built-in Realtek first. Owner then confirmed Realtek selected in Windows and Riff closed. Read-only endpoint inventory confirmed Speakers (Realtek(R) Audio) is the Windows default; no endpoint was changed by the agent. The initial inventory had shown Noise Airwave Max XR as default, so no playback was started until the owner changed it.

Starting code: ca9c78c4ec59df1d7553870657b30660143350c3, desktop/foundation. R2.30 is committed. All work stays in the desktop worktree. No R2.31/Phase 3 work. No account sign-in, credentials or real account writes. No automatic system/device changes or app-window launch. The corrected Realtek muted native baseline passes 33 tests / two suites, zero failures/errors/skips. The final desktop lane passes 1,147 tests / 229 suites, zero failures/skips, with compile and provider-jvm PASS. Owner listening observations are recorded below; no complete listening acceptance is claimed.

## Evidence

Ignored evidence directory: artifacts/desktop/r1-13-listening-20261114. Endpoint inventory logs contain friendly names/default status only, not opaque IDs. realtek-before.log confirms Realtek; realtek-native-baseline.log records the fresh nativeBackgroundTest, excluding the audible loopback case. The current native bridge includes only R2.30’s approved track-tag extension beyond the earlier restored audio baseline.

## Native baseline and test corrections

| Run | Pass / fail / skip | Evidence under the ignored session directory |
|---|---|---|
| Fresh baseline after R2.30 | 30 / 3 / 0 | realtek-native-baseline.log, baseline-before-fix/ |
| Three failures rerun alone | 0 / 3 / 0 | failures-alone.log, alone-before-fix/ |
| Eligible-fixture focused batch | 3 / 1 / 0 | eligible-fixtures.log, eligible-attempt-one/ |
| Stalled-decode case alone with diagnostics | 1 / 0 / 0 | stall-boundary-diagnostic.log, isolated-boundary-pass/ |
| Full corrected muted baseline | 33 / 0 / 0 (two suites) | realtek-native-corrected.log, full-corrected/ |
| Desktop lane | 1,147 / 0 / 0 (229 suites), PASS_LOCAL | desktop-lane.log; artifacts/quality/lanes/desktop-20261114T150334Z/ |

Only `NativeAudioIntegrationTest.kt` changed. R2.30 correctly suppresses outgoing fades below twice the fade duration plus ten seconds; the old clips were shorter than that. The stall, restored-pair and failed-next recovery fixtures now use the existing long actual Windows recording for the outgoing deck. Restoration seeks near its real fade boundary, and duration assertions ensure the cases exercise an eligible fade. Evidence names match the actual sources. The failed-prefetch helper also verifies the unavailable-next case with that recording.

The incoming stall's injected-decoder cleanup watchdog started during queue preparation, before the consumer's ten-second assertion. The eligible-fixture batch timed out waiting for buffering, while its isolated diagnostic rerun passed. Its injection watchdog now outlives the assertion (30 seconds, with unconditional finally release); the acceptance wait remains ten seconds, the finish wait fifteen seconds, and exact boundary/frame-count/PCM tolerances remain unchanged. This harness ordering correction is not a declared flaky-test exception or a production audio fix. The final full native suite passes with all assertions intact. No native bridge or production mixer change is retained. The final receipts show 1,508,822 submitted frames with zero sample difference across the incoming stall; failed-next recovery preserves all 1,337,339 primary frames with zero tail error. The muted actual-WASAPI scheduling test reports zero underrun frames and 18 ms pause response after its 180 ms injected stall. These receipts are copied into the session directory; none is a listening/loopback result.

## Listening sequence

Each row needs an owner observation; automated playback/frame counts cannot prove what was heard. Use the owner’s local Tiger King instrumental and Aperture vocal recording, both already supplied for silent processing, rather than a network/account source. Keep Windows volume comfortable. Before playing in the app, turn off any ListenBrainz/Last.fm scrobbling connection and use local files only. The owner opens and controls Riff; select Follow Windows default (Realtek), not an old fixed Bluetooth selection.

| Check | Owner action / expected observation | Result |
|---|---|---|
| Realtek basic playback | Play instrumental; pause/resume several times; seek forward/backward. No warning, crackle, unexplained gap or position jump. | Partial: owner says playback is fine. Seek-bar clicks intermittently restart the song, varying by song/attempt. Seek check fails; owner explicitly defers investigation. Pause/resume and absence of warnings were not separately confirmed. |
| Natural queue / edits | Two real songs; reorder upcoming, add another occurrence, remove upcoming, Next/Previous; repeat off/all/one. One action per gesture; no crash, stuck transport or abrupt unintended cut. | Owner reports the instructed queue-edit and Next/Previous check works: add two upcoming songs, swap them, remove one, then Next and Previous once each with sleep/repeat off. Repeat One passed separately; Repeat All remains pending. |
| Plain transitions | Enable Plain/Crossfade with six seconds; listen into the next long local song. Both overlap cleanly; no extra volume jump. Disable and compare natural/gapless handoff on suitable material. | Six-second Plain crossfade passed: owner reports “works” after the instructed Tiger King → Aperture natural-ending check, repeat/sleep off. Owner also reports the natural handoff works with transitions disabled. Album gapless acceptance remains pending; the unrelated pair does not establish it. |
| Smart / Automix | Same long local pair with acquired audio; listen to each mode and compare timing/level with Plain. Change mode/length mid-overlap; the started plan stays stable. | Smart and Automix natural handoffs passed: owner separately reports “works” for each instructed same-pair check. Mid-overlap Crossfade → Smart mode change also passed: owner reports “works” with sleep/repeat off. Mid-overlap six-to-twelve-second Crossfade length change also passed: owner reports “works” for the instructed smooth current overlap. Later-transition duration was not separately confirmed. |
| Eligibility / cancellation | Repeat-one and any active sleep timer suppress overlap. Enable sleep during an overlap; smooth cancellation, ordinary next song still arrives unless the chosen sleep rule stops it. | Repeat-one passed: owner reports “works” with six-second Crossfade enabled and another song queued; the same song repeats without blending into the queued song. “This song” sleep stop also passed: repeat off, Crossfade enabled and next queued; playback stops at the current song’s end without starting/blending into next. Mid-overlap two-song timer check did not pass: owner reports disrupted overlap and subsequent absent crossfades despite toggling Crossfade. Owner confirms crossfade returns after explicitly cancelling the timer and restarting the pair with Sleep Off. Persistent restoration failure is not reproduced; owner later clarifies the overlap stopped smoothly, so that listening aspect passes. Other sleep modes remain pending. |
| Silence / DSP | Compare end-silence and all-silence toggles, EQ/normalisation/boost at safe levels, speed and pitch; hear skips/edges and verify original song/lyric position follows. | EQ preset and off/on switching passed: owner reports “works” during playback with the instructed audible change and no crackle/stop/restart. Playback speed at 0.75×, 1.25× and back to 1× also passed, with the instructed roughly preserved musical pitch and no crackle/unexpected pause/restart. Pitch at +2, −2 and reset to 0 with speed at 1× also passed, with the instructed higher/lower pitch at the same tempo and no crackle/pause/restart. Boost works at lower Riff volume: owner confirms the instructed 25%-player-volume / 150%-boost comparison. Earlier higher-volume inaudibility is not fully explained; limiter/headroom is a possible factor, not a confirmed live-app cause. Silent production-DSP measurement and six headless host/DSP focused checks pass. Local-recording normalisation off/on switching also passed: owner reports “works” for unchanged volume and no crackle/pause/restart. Known-provider attenuation is unobserved. Skip end silence on the verified Tiger King quiet tail also passed: owner reports “works” for the instructed natural handoff with other skipping/transitions/sleep/repeat off. Skip all silence also passed on the same quiet tail with Skip end silence off: owner reports “pass” for shortening it without crackle or cutting audible music. Long internal quiet sections remain unobserved. |
| Sing | Prepare the full vocal recording locally; compare Original/instrumental, seek and toggle, including speed/pitch. Note artifacts/voice removal quality; original remains playable. | Local-file readiness passed: owner reports “works” after the instruction to add/play the downloaded Aperture file and reopen Sing for Prepare instrumental. Earlier Loading screenshot was on a YouTube/provider source. Preparation completion, original playback during preparation and audible Remove vocals off/on comparison also passed: owner reports “works” for the instructed vocal-section check. Combined 1.25× speed / +2 pitch and Remove vocals off/on switching also passed: owner reports “works” for maintaining roughly the same place without restart/freeze/crackle, followed by resets. Seeking remains deferred. |
| Physical controls | Actual media keys/headset controls: play/pause/next/previous once per press; Windows metadata and lyrics follow the heard song. | Physical keyboard media buttons with Riff unfocused passed: owner reports “works” for Play/Pause twice and Next/Previous once each without double actions. Windows media card also passed: owner reports “works” for title/artist/artwork matching, pause/resume state updates and Next metadata updates. Lyrics and headset-specific controls remain pending. |
| Reconnect / mute | Check default-off and enabled options, Windows mute/unmute, manual-pause cancellation, output switching and same-output return; user changes hardware/settings. | Both options off / Windows mute-unmute passed: owner reports “works” for continued position progress while muted and later-position sound return without restart. Enabled Pause on mute with reconnect off also passed: owner reports “works” for automatic pause while Windows is muted and resume near the same place on unmute, without restart/skip-ahead. Manual-control override also passed: owner reports “works” for Play then Pause while Windows remains muted, staying paused on unmute and later explicit Play recovering. Reconnect remains pending. |
| Bluetooth comparison | After Realtek baseline, owner selects/reconnects Google speaker. Repeat startup, pause/resume, seeks and transitions; record each output separately. | Failed: owner reports headphones work, but Google speaker shows IllegalStateException: Audio engine closed; waiting ten seconds and pressing Play repeats it. Speaker pause/resume and transitions are not accepted; seeking remains deferred. |

## Owner launch for this session

Run the following in a separate PowerShell window only after background checks finish. This launches the current source with a fresh, ignored profile; it does not load the normal profile's signed-in/scrobbling connections. The owner opens the window and chooses when to play. Leave the terminal open until Riff exits.

```powershell
Set-Location -LiteralPath 'C:\Volume D\Riff\.claude\worktrees\desktop'
$env:JAVA_HOME='C:\Volume D\Riff\.claude\worktrees\desktop\.toolchain\jdk-21.0.12.1+1'
$env:GRADLE_USER_HOME='C:\Volume D\Riff\.toolchain\gradle-user-home'
$env:ANDROID_HOME='C:\Volume D\Riff\.toolchain\sdk'
.\gradlew.bat -PriffDesktop=true :desktop:run '--args=--data-dir ../artifacts/desktop/r1-13-listening-20261114/profile' --offline --console=plain
```

First owner check: select Follow Windows default in Settings → Sound → Audio output and confirm Realtek is still the Windows default. Add the supplied local Tiger King recording, play for about 30 seconds, pause/resume three times and seek forward/backward twice. Report whether sound is clean, the position follows and any warning appears. Stop before transitions/device switches so observations stay attributable to this baseline.

## Distinct remaining gates

This session can close only observed listening/device checks. R1.13/PLAN 2.16 also retain native acceptance, aligned recorded/loopback timing, full-mixer JFR, a 30-minute queue-edit soak (an edit every 10 seconds), and the existing eight-hour reliability obligation. The current PhaseThreeSoak runner has seeks/speed/EQ/crossfade actions but no queue-edit option; it cannot be claimed as the required queue-edit soak unchanged. Loopback recording, destructive worker/Explorer operations and account-dependent checks are not silently included in a listening report. No checkbox closes from memory-output or a short manual trial alone.

## Files changed for the baseline checkpoint

- `desktop/src/test/kotlin/com/musicglass/desktop/NativeAudioIntegrationTest.kt`: eligible actual-recording fade fixtures, near-boundary restoration, bounded injection watchdog and diagnostic failure details; production code unchanged.
- `PLAN.md`: dated Task 2.16 checkpoint; task remains unchecked.
- `docs/desktop/recovery-audit-2026-11-11.md`: current R1.13 baseline and remaining gates.
- `docs/desktop/phase-3-status.md`: latest phase-exit native evidence without claiming phase acceptance.
- `docs/desktop/unfinished-acceptance.md`: listening and longer acceptance still open.
- `docs/README.md`: index this session.
- This session document: observations, failed/passing receipts, launch instructions and listening matrix.

No capability or parity row closes from this test-only checkpoint. The desktop lane reports the existing non-blocking Android source-drift advisory. No known flaky-test waiver was used. Work remains on desktop/foundation and will be committed locally; no push.

## Launch quoting correction · 14 November 2026

The owner reported that the original absolute profile path split at the space in `Volume D`, causing Gradle task selection to fail before launch. The command above now passes a relative path without embedded quotes. A successful `--dry-run` verifies the run task receives exactly `--data-dir` and `../artifacts/desktop/r1-13-listening-20261114/profile`; its working directory is the worktree's `desktop` module, so the profile resolves to the intended ignored session directory. Evidence: launch-dry-run.log and launch-workdir-dry-run.log in the session evidence directory. No application window or playback was started. This documentation-only fix does not change the earlier native/desktop test results or close any listening check.

## Owner observation and deferral · 14 November 2026

Owner reports that playback is fine, but clicking the seek bar intermittently starts the song from the beginning rather than seeking to the chosen position. The issue varies by attempt/song. This is an observed seek failure; its UI/host/decoder cause has not been established. The owner explicitly requested leaving it for later, so no investigation or code repair is started. Basic listening is partial, not a full pass; no additional pause/resume or warning result is inferred. The next Plain transition check should let the first song end naturally rather than rely on seeking. R1.13 remains open with this deferred defect and the other pending checks.

## Owner Plain crossfade observation · 14 November 2026

Owner reports “works” for the instructed six-second Plain crossfade from Tiger King into Aperture, letting the outgoing song finish naturally with repeat and sleep off. Record that scoped listening check as passed. This does not establish no-fade/gapless, Smart/Automix, mid-overlap edits or the deferred seek behavior. Next is Smart on the same local pair.

## Owner Smart observation · 14 November 2026

Owner reports “works” after switching to Smart and letting the same two local songs hand off naturally. This passes the scoped Smart listening check; it does not prove which internal analysis/fallback plan rendered or establish Automix, mid-overlap edits or the deferred seek behavior. Next is Automix on the same pair.

## Owner Automix observation · 14 November 2026

Owner reports “works” for the instructed Automix natural handoff on the same two local recordings. Record the scoped listening check as passed without inferring the internal analysis/fallback path. Plain, Smart and Automix now each have an owner listening observation; mid-overlap setting changes, no-fade comparison and other rows remain open. Next is the normal natural handoff with transitions disabled; these unrelated recordings cannot establish sample-contiguous album gapless playback.

## Owner no-transition observation · 14 November 2026

Owner reports “works” for the instructed natural handoff with transitions and repeat off: the next song should start once without getting stuck, restarting or stuttering. This passes the scoped normal handoff check; silence already in the recordings was explicitly excluded from failure. It does not establish sample-contiguous album gapless playback. Next is repeat-one transition suppression with a queued next song.

## Owner Repeat One observation · 14 November 2026

Owner reports “works” for the instructed Repeat One check with six-second Crossfade enabled and another song queued: the same song repeats without blending into the next queued song. Record that scoped repeat-one suppression check as passed. Sleep suppression, mid-overlap cancellation and the remaining matrix rows are still pending. Next is stopping after the current song with repeat off.

## Owner “This song” sleep observation · 14 November 2026

Owner reports “works” for the instructed “This song” timer check with repeat off, six-second Crossfade enabled and another song queued: stop at the current song’s natural end without blending into or starting next. Record this specific sleep-stop/suppression check as passed. No result is inferred for other timer modes or activating a timer during an existing overlap. Next is mid-overlap timer activation using a two-song timer, so an ordinary next song should remain playable.

## Owner mid-overlap sleep report: not passed · 14 November 2026

After selecting “2 songs” during the overlap as instructed, the owner reports that the crossfade was disrupted and subsequent crossfades no longer worked, even after toggling Crossfade off/on. Do not mark the cancellation/restoration check passed. No pop, exact cancellation envelope, subsequent queue sequence or timer-Off state was separately established.

Read-only inspection confirms `blendPolicyAllowed` requires SleepMode.Off: a still-active two-song timer intentionally suppresses crossfade regardless of the Crossfade toggle. `configureSleep` aborts an active blend and preserves the ordinary next entry. This explains a possible active-timer state, not a proven cause of the report or proof that cancellation sounded smooth. Requested comparison: explicitly Cancel the timer, confirm Off, keep repeat off and six-second Crossfade on, then restart the same two-song queue and let the first end naturally. Await the owner's result before deciding whether crossfade restoration has regressed. No production change, automatic app/device control or playback was performed.

## Owner timer-Off comparison · 14 November 2026

Owner confirms “Yes, crossfade returns with sleep Off” after the requested explicit cancellation, Off status and fresh same-pair check. Record restoration under that exact sequence as passed. The preceding ongoing suppression is consistent with the active timer policy; no persistent crossfade restoration failure is reproduced by this comparison and no production repair is claimed. This does not establish smooth cancellation of the original overlap: the owner had described it as disrupted, so that narrower listening gate remains unresolved. Next independent check is changing transition mode during an overlap with sleep and repeat off; this should preserve the already-started transition rather than cancel it.

## Owner mid-overlap mode-change observation · 14 November 2026

Owner reports “works” for the instructed switch from six-second Crossfade to Smart while both local songs overlap, with sleep and repeat off. The scoped listening expectation was that the current overlap finishes smoothly without restarting or cutting either song. Record this mode-change check as passed; it does not establish a length change or resolve the earlier sleep-cancellation quality report. Next is changing Crossfade length during an already-started overlap.

## Owner mid-overlap length-change observation · 14 November 2026

Owner reports “works” for changing Crossfade from six to twelve seconds while the pair overlaps, with the instructed expectation that the current transition finishes smoothly without restart, cut or sudden stretching. Record current-overlap stability as passed. No measured duration or separate later-transition timing confirmation is inferred. The earlier sleep-cancellation quality report remains unresolved. Next independent check is queue editing during ordinary playback.

## Owner queue-edit / navigation observation · 14 November 2026

Owner confirms the last instructed check works: while a song plays, add two upcoming songs, swap their order, remove one, then press Next and Previous once each, with sleep/repeat off. The instructed expectation was uninterrupted current audio during edits and one action per navigation gesture without freezing or extra skips. Record those two scoped scenarios as passed. This short manual check does not replace the 30-minute queue-edit soak or establish Repeat All. Next independent check is EQ switching during ordinary playback.

## Owner EQ observation · 14 November 2026

Owner reports “works” for enabling EQ, selecting a noticeably different preset and switching EQ off/on during ordinary playback at comfortable volume. The instructed expectation was an audible change without crackling, stopping or restarting. Record that scoped EQ switching check as passed; this does not establish every preset/profile or the other DSP controls. Next independent check is playback speed.

## Owner playback-speed observation · 14 November 2026

Owner reports “passed” for changing playback speed to 0.75×, then 1.25×, then back to 1× while a song plays. The instructed listening expectation was slower/faster playback with roughly preserved musical pitch, without crackling, unexpected pauses or restarting. Record this scoped speed check as passed; no measured pitch accuracy, seek result or lyric timing is inferred. Next is the independent pitch control with speed at 1×.

## Owner pitch observation · 14 November 2026

Owner reports “passed” for changing Pitch / Key to +2 semitones, then −2, then resetting to 0 while speed stays at 1×. The instructed expectation was higher/lower pitch at the same tempo without crackling, pauses or restarting. Record this scoped pitch listening check as passed; no measured cent accuracy, seek result or shifted-blend behavior is inferred. Next is a modest volume-boost adjustment with Windows volume low.

## Owner boost report and silent isolation · 14 November 2026

Owner reports Volume boost has absolutely no effect on loudness. Do not mark boost listening passed. Read-only settings inspection found the amount saved (298%) and the toggle off at inspection time; this does not prove the prior live worker state. UI commands persist the amount/enable flag and send canonical DSP gain; the worker routes it to the final production gain/limiter stage. No code defect is established by that trace alone.

An ignored Java source-launcher probe decoded the owner-approved Tiger King file from 45 seconds for ten seconds and processed it through the unchanged production FloatDesktopDsp, with no output sink. At Riff gain/volume 0.2, 120% changes RMS by +1.584 dB and 298% by +9.484 dB; at volume 0.8, +1.584 / +7.981 dB; at volume 1.0, +1.582 / +6.593 dB, with the peak limiter bounding output. Handles return to baseline. This verifies that stage on this recording, not the live app, Windows enhancements or perceived output. Probe source/results: BoostProbe.java / boost-probe.log in the session evidence directory.

Existing DesktopSoundPolicyTest and FloatProductionDspTest pass headlessly: six tests, zero failures/errors/skips. The host test queries the injected runtime’s actual dspGain; the DSP tests exercise gain/limiter behavior. Evidence: boost-focused.log and boost-focused-results/. No source change or new test was needed. Requested owner isolation: Riff’s own volume about 25%, comfortable Windows level, boost at 150%, compare off/on and confirm the displayed level stays set. No further maximum-boost test was requested. Await that observation; no production fix or listening pass is claimed.

## Owner lower-volume boost comparison · 14 November 2026

Owner confirms “it works at a lower volume inside riff” in response to the requested comparison at about 25% Riff volume with boost toggled off/on at 150%. Record audible boost as working within that lower-player-volume scope. The displayed amount remaining at 150% was not separately confirmed. The earlier higher-volume report is retained; the measured production peak limiter makes headroom a possible explanation, but the owner observation does not establish a live-app limiter or Windows processing diagnosis. No code was changed. Next is the local-recording normalisation control check: unknown/local loudness should remain unchanged, without a playback interruption. Known-provider attenuation remains a separate unobserved path.

## Owner local normalisation observation · 14 November 2026

Owner reports “works” for toggling Normalize provider volume off/on during local-recording playback, with boost off. The instructed expectation was unchanged local level and no crackling, pause or restart. Record only this scoped local-path check as passed; no known-provider loudness attenuation, metadata availability or account source is inferred. Next are silence-skipping checks, which require actual suitable quiet content rather than treating an unchanged song as success.

## Silent preparation for the end-silence check · 14 November 2026

Existing FFmpeg null-output scans at −50 dB found only a trailing 1.617-second peak-quiet run in Tiger King and a 0.501-second tail in Aperture, with no half-second internal run at that peak threshold. This diagnostic is not the production RMS classifier or all-silence classification.

A separate decode-only source launcher calls the unchanged production `scanSilenceTail` on Tiger King: duration 307187 ms, audible end 305837 ms, usable quiet tail **1350 ms**. No output sink is opened and native handles return to baseline. Evidence: tiger-quiet-scan.log, aperture-quiet-scan.log, SilenceTailProbe.java and tiger-production-silence-tail.log under the session evidence directory. This supplies suitable material for an owner end-silence check; it does not itself pass listening. Requested setup: transitions, sleep, repeat and Skip all silence off; Skip end silence on; Tiger King followed by Aperture. Let the first finish naturally and observe the next starts around 5:06 rather than waiting through the quiet tail to 5:07, without cutting audible music or crackling. Await the owner observation. All-silence listening still requires its own suitable-content check.

## Owner end-silence observation · 14 November 2026

Owner reports “works” for the instructed Tiger King → Aperture end-silence check, with transitions/repeat/sleep/Skip all silence off and Skip end silence on. The expected result was omitting the verified approximately 1.35-second quiet tail, without cutting audible music or crackling. Record this scoped end-silence listening check as passed; no exact manual timing measurement or other-song/classical behavior is inferred. Next is the independent Skip all silence control, with end-silence skipping off.

## Owner all-silence tail observation · 14 November 2026

Owner reports “pass” for Skip all silence on Tiger King → Aperture with Skip end silence, transitions, sleep and repeat off. The instructed expectation was shortening the known quiet tail again without crackling or cutting audible music. Record this scoped independent all-silence-tail check as passed; it does not establish long internal silent sections or other material. Next is Sing on the previously supplied vocal recording, with both silence-skipping options off.

## Sing loading screenshot and source identification · 14 November 2026

Owner supplied a screenshot saying the song is still loading and Sing can prepare once the whole song is cached. Read-only inspection of the isolated session checkpoint found current title **Bad Habits**, guest scope, YouTube/provider source; all 80 retained queue source descriptors at inspection were provider descriptors. No remote URLs, credentials or account details were printed or changed. This establishes the current checkpoint, not the source used for every earlier observation.

`SingController.acquire` immediately accepts a complete local file, but a provider source must export fully acquired encoded audio from the worker before preparation. The screenshot therefore does not demonstrate a local-file readiness defect. No production change or successful Sing preparation is claimed. Next owner action: add and explicitly play the previously supplied local Aperture .m4a from File Explorer, then reopen Sing and use Prepare instrumental. Prior listening receipts describe the requested pair/setup and the owner's responses; the actual source/pair was not independently verified at those earlier moments. Do not use those receipts to certify local-versus-provider parity or exact source-specific timing. In particular, earlier local-normalisation and quiet-tail source-specific results remain owner-reported under the instructions rather than independently confirmed source identity.

## Owner local Sing readiness observation · 14 November 2026

Owner reports “works” in response to adding/playing the downloaded Aperture .m4a and reopening Sing, with the stated expectation that Prepare instrumental becomes available. Record local-file readiness within that instructed scope as passed. The response does not separately establish preparation completion, playback continuity during preparation or audible vocal removal. Next: prepare, wait for Instrumental ready, and compare Remove vocals off/on during a vocal section.

## Owner Sing preparation / vocal-removal observation · 14 November 2026

Owner reports “works” for Prepare instrumental → Instrumental ready, checking the original remains playable during preparation, and comparing Remove vocals off/on during a vocal section. The instructed expectation was noticeably quieter vocals with removal enabled and no playback stop/restart. Record this scoped preparation and audible comparison as passed; no quantitative separation quality or artifact rating is inferred. Next is toggling Original/instrumental with non-neutral speed/pitch, then resetting them. Seeking remains deferred under the earlier owner instruction.

## Owner Sing combined-control observation · 14 November 2026

Owner reports “works” for speed 1.25× and pitch +2, toggling Remove vocals off/on, then restoring speed 1×, pitch 0 and vocal removal off. The instructed expectation was roughly retained song position with no restart, freeze or crackle. Record this scoped combined-control check as passed; it does not establish seek correctness or measured sample alignment. Sing seeking remains deferred. Next are genuine physical media-control observations; no fake transport test replaces them.

## Owner physical keyboard media-button observation · 14 November 2026

Owner reports “works” for the instructed physical keyboard media-button check with Riff unfocused: one Play/Pause press pauses and another resumes; one Next advances one song; one Previous causes one action without double-skipping. Record these keyboard actions within that instructed scope as passed. Do not infer headset buttons, Stop, OS overlay seeking, another app’s selected-session routing or Windows metadata/lyric correctness. Next is the Windows displayed song-information comparison.

## Owner Windows media-card observation · 14 November 2026

Owner reports “works” for opening Windows Quick Settings / Riff media card and checking song title, artist and artwork against playback, pause/resume state updates and Next updating the new song. Record these scoped Windows display checks as passed. No lyric timing, exact timeline seek/progress, headset buttons, another app’s routing or Explorer-recovery result is inferred. Next is Windows mute/unmute with both automatic output behavior options off.

## Owner mute opt-out observation · 14 November 2026

Owner reports “works” with Pause on mute and Resume when the output comes back both off: play, mute Windows for about five seconds, then unmute; Riff should keep progressing while muted and return sound at the later position without restarting. Record this scoped opted-out mute check as passed. This does not prove first-run defaults, enabled behavior, manual-pause override or device reconnection. Next is Pause on mute enabled while reconnect remains off.

## Owner enabled mute observation · 14 November 2026

Owner reports “works” with Pause on mute enabled and Resume when the output comes back disabled: Windows mute for five seconds should pause Riff, and unmute should resume near the same place without restart or skip-ahead. Record this scoped independent mute-policy behavior as passed. Next is manual-control override while Windows remains muted: deliberately Play then Pause, leave Riff paused, unmute and verify no automatic restart, then explicitly Play to recover. This sequence tests cancellation by manual transport actions rather than asking for a redundant Pause gesture when the UI already presents Play.

## Owner manual mute-resume override observation · 14 November 2026

Owner reports “works” with Pause on mute enabled: after Windows mute automatically pauses Riff, manually Play then Pause while still muted; unmute should leave it paused, and explicit Play should restore ordinary playback. Record this scoped manual-control cancellation/recovery sequence as passed. This does not establish every cancellation trigger or device-loss recovery. Next is Google Bluetooth startup and pause/resume, with both route options off and the owner choosing the Windows output. Seeking remains deferred.

## Speaker failure, recovery work and owner sequencing · 14 November 2026

Owner reports playback works on headphones, but the Google speaker shows “IllegalStateException: Audio engine closed”; output switches pause playback. With automatic reconnect disabled, pausing after endpoint loss is expected, but the closed-engine error is not. Owner confirms that leaving the speaker selected, waiting ten seconds and pressing Play still shows the error. Bluetooth speaker acceptance fails; do not replace it with a headphone pass.

A headless injected-output regression reproduces a host recovery defect: after the fourth endpoint failure within the three-automatic-restarts-per-minute limit, explicit Play reaches a closed mixer instead of recreating it. An implementation/test change is in progress; it is not yet validated by the desktop lane, committed as a fix or accepted on the actual speaker. No native/audio-driver change or agent playback/window action was performed. This reproduces a recovery defect, not the speaker's underlying startup cause.

The owner then requested finishing manual checks first because time is limited. Defer further implementation/lane work until the manual session is complete; collect the already-running focused test result. Owner also clarified the earlier sleep cancellation: **“The overlap stopped smoothly.”** This passes that scoped cancellation-quality check; restoring crossfade after explicit Sleep Off had already passed. Next manual check is reconnect opt-out on the working headphones, if available; failed-speaker checks stay open for retest after repair.

Already-running recovery focused checks completed: 29 tests / three suites pass, zero failures/errors/skips (device-recovery-focused.log / device-recovery-focused-results/). The original new regression failed before the implementation change (device-recovery-red.log / .xml). These injected-output results do not certify Google playback; desktop-lane validation and local fix commit remain deferred until after the manual checks, as requested.

## Manual sequence blocked by playback and close failure · 14 November 2026

Owner reports “no song is playing anymore” before the requested headphone reconnect opt-out check could complete. That check remains blocked, not passed. The owner then could not close Riff; a dialog named an OS integration contract class. The agent verified the exact MainKt development process and its child AudioWorkerMain in this worktree, stopped only those two processes and confirmed neither remained. No other Java/Gradle app was stopped. No app window was opened or sound played.

With the manual sequence blocked, headless validation of the [recovery correction](audio-recovery-retry-status.md) resumed: final focused **31 tests / three suites pass**, zero failures/errors/skips. Added Pause-during-retry and persistent-failure bounds pass; exact checkpoint assertions use the actual last paused position. Final desktop lane **PASS_LOCAL: 1,150 tests / 229 suites, zero failures/skips; compile/provider-jvm PASS**; no actual speaker recovery is claimed. Keep Riff closed during builds: development classpath output can change during compilation. The close dialog’s underlying cause is not independently established, and this fix is not packaged close-handler acceptance. Remaining owner work is one restart and baseline playback on a known working output, then speaker/reconnect retests when time permits; deferred seeking and long acceptance gates remain separate.

Final recovery-fix validation: **PASS_LOCAL: 1,150 tests / 229 suites, zero failures/skips; compile/provider-jvm PASS**. Receipt: artifacts/quality/lanes/desktop-20261114T180240Z/lane-summary.json. Source-drift remains an existing advisory. The fix is ready for a fresh owner launch; no agent window or sound test followed closure. R1.13 is still open.
