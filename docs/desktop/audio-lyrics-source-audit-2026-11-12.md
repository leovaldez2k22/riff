# Audio and lyrics source audit — R2.10

12 November 2026, desktop/foundation after R2.9. Scope: full-file behavior/source review, small testable corrections and explicit remaining tasks. **18** current register rows match the Step 5 file table, not the stale audit count of 20 (nor the earlier 17). **Original 12 November result: 11 close** as ported/adapted/not applicable; **seven remained to do with named task IDs**, not generic Phase 7/8 placeholders. **14 November implementation follow-up:** R2.29/R2.21 close AudioBoostSettings, and R2.30 closes AnalysisStore, AudioTransitionCoordinator, Crossfade and TrackAnalysis. 15 November follow-up: R2.31 closes LyricsRepository headlessly; SettingsSound retains R3.2/R3.4 work. Physical acceptance remains separate. No listening, physical endpoint or displayed-window acceptance is inferred from units.

Owner decisions this step: fresh plain-crossfade default **six seconds**, preserve existing saved values/legacy two-second migration; **Skip all silence becomes a separate R2.29 task**; **retain desktop classical end-silence protection**. The owner also chose Android repeat-one/short-track/all-active-sleep eligibility for R2.30; existing repeat-one presentation tests describe the old behavior and must change in that follow-up, not in this audit. Switches stay off by default. No product decision remains pending.

Every listed Android file was read in full and its recent `git log --oneline -- <path>` checked. Histories include edition split/cross-edition cache preservation, Automix-only model use, the 31 October transition fixes, output control changes and lyrics cache/source-choice/translation additions. Exact latest commits read follow each section; executable mappings are in `ported-files.json`. A reviewed baseline does not imply a deferred integration gap is implemented.

## Row outcomes and rules

### AnalysisStore

**adapted (R2.30, 14 November 2026).** Android `app/src/main/java/com/musicglass/personal/AnalysisStore.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/automix/AnalysisStore.kt`.

RAN1; SHA-1 filenames plus embedded key; versions 1/light and 2/model; 3,000-entry touched LRU; decode caps 100,000 blocks/10,000 beats. Android preserves a valid learned file when a light reader requests it, stripping learned beats for a light read. Ported both preservation cases now. Desktop additionally caps files at 128 KiB, validates finite/ranged/ordered data, rejects trailing bytes and syncs atomic writes.

Evidence: `AnalysisCacheValidationTest (including copied switching/unsupported-request cases)`. R2.30 adds acquired sparse Smart analysis and power/policy-gated completed-download priming. Context/power-service singleton is adapted to owned Windows services. See transition-integration-status.md; R1.13 remains held.

### AudioBoostSettings

**adapted (R2.29/R2.21, 14 November 2026).** Android `app/src/main/java/com/musicglass/personal/AudioBoostSettings.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/DesktopSoundPolicy.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/host/SettingsStore.kt`.

Boost off, 200% default clamped 100–300%, disabled unity; normalization/end-silence/all-silence/reconnect/mute all off. Supported desktop controls match; existing enabled desktop preferences retain their former 150% gain.

Evidence: `DesktopSoundPolicyTest; SettingsStoreTest`. R2.29 implements all-silence; R2.21 implements the reconnect/mute controls headlessly. See all-silence-status.md and output-resume-status.md; R1.13 hardware/listening remains held.

### AudioOutputControls

**adapted.** Android `app/src/main/java/com/musicglass/personal/AudioOutputControls.kt` at `60786c935060f8bc491a386bd250d20e6275f2fc`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/AudioEndpoints.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/SettingsStage.kt`.

Android system music volume/max, 500 ms route poll, API-34 picker / older Bluetooth Settings, API-31-safe route types / API-33 routed devices, names/icons, lyrics/queue shortcuts, large-text name suppression >=1.6 and optional Cast. Windows instead uses stable active-render endpoint IDs, friendly names, nullable Follow Windows default, explicit refresh, durable choice and checkpointed worker recovery, shared mode only. Per-app volume remains the desktop adaptation. Android API levels/Intents/haptics do not port; Cast excluded D9.

Evidence: `OutputDeviceContractTest; OutputDeviceControlsTest; BlendConfigurationTest idle worker`. Remaining: **R1.12/R1.13: real screen, enumeration, physical switching/listening.**

### AudioOutputPolicy

**not applicable.** Android `app/src/main/java/com/musicglass/personal/AudioOutputPolicy.kt` at `161ab9cad11e620423c509dd3a1fafc5e169103d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/AudioEndpoints.kt`.

Android numeric device types (phone 1/2, speaker 24/27, headphone 3/4/8/22/26/23) and speaker/earbud brand heuristics choose Android route icons. Windows opaque endpoint IDs/names are not Android types; no invented mapping is applied.

Evidence: `OutputDeviceContractTest`. Remaining: **None for the Android-only heuristic; endpoint acceptance remains with AudioOutputControls.**

### AudioSessionEffects

**adapted.** Android `app/src/main/java/com/musicglass/personal/AudioSessionEffects.kt` at `75356c49c81b8b4463fb3dc545e0783601ed98c2`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/FloatDesktopDsp.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/DesktopNormalization.kt`.

Android opens/closes positive audio sessions, applies LoudnessEnhancer/control checks and exception fallback to PCM, releases once; millibels=2000*log10(gain<=3), zero for invalid/unity/below-unity. Broadcasts/OEM session ownership are Android-only. Desktop uses one owned PCM boost/limiter and independent deck normalization rather than a fabricated native enhancer.

Evidence: `DesktopSoundPolicyTest; NormalizationContractTest; CanonicalEqualizerContractTest`. Remaining: **R1.13 audible/system-enhancement checks.**

### AudioTransitionCoordinator

**adapted (R2.30, 14 November 2026).** Android `app/src/main/java/com/musicglass/personal/AudioTransitionCoordinator.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDualDeckMixer.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/automix/DesktopAutomixAnalysis.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/DesktopNormalization.kt`.

Android IO analysis: 24 envelope / 64 genre / 64 vocal LRU, model-mode invalidation, cached-tail every eight playing 250 ms turns (paused 1 s), 2 s duration slack, own normalization/boost for each player, metadata-only vocal/genre facts, bounded 2,048 loudness/missing-entry records and once-per-plan logs. Desktop distributes ownership across shared-clock mixer, worker, host hints and acquired leases. No duplicate outgoing AudioTrack is needed.

Evidence: `BlendConfigurationTest; TransitionFactsContractTest; NormalizationContractTest; SilenceMixerContractTest`. R2.30 supplies production file/provider track numbers, live/video/source guards, sparse Smart inputs and download priming. See transition-integration-status.md; physical/recorded/JFR/listening acceptance remains held.

### Crossfade

**adapted (R2.30, 14 November 2026).** Android `app/src/main/java/com/musicglass/personal/Crossfade.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/DesktopDualDeckMixer.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/host/SettingsStore.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/host/HostContext.kt`.

Off; six-second Android default, clamp 1–12 s; old Smart Boolean migration; selecting a mode enables it. Android automatic fades exclude repeat-one/last/live/video/episode/unsupported source/all active sleep; duration>=2*fade+10 s, remaining min(1.5 s,fade/2)..fade; prepare within fade+30 s. Shared-clock sample-count fade/immutable plan replaces duplicate-tail synchronization, not eligibility. Owner chose fresh desktop 6 s now; valid saved lengths remain exact; missing/invalid legacy settings and old sessions retain 2 s. New session fallback preserves mode/length.

Evidence: `SettingsStoreTest fresh/current/legacy cases; BlendConfigurationTest; TransitionFactsContractTest`. R2.30 implements the repeat-one/short-track/all-sleep/source guards and complete facts, with smooth cancellation and immutable active mode/length. R1.13 recorded/ear checks remain held; see transition-integration-status.md.

### EqualizerConfig

**ported.** Android `app/src/main/java/com/musicglass/personal/EqualizerConfig.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/CanonicalEqualizerCurve.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/CanonicalEqualizerPanel.kt`.

Disabled Dynamic; x/y zero, unfocused, seven zero manual bands, Flat, balance zero. Frequencies 60/150/400/1k/2.5k/6k/14k; Q=1; ±12 dB; ±5 tone at 1.2 dB; ten sections; 0.75 dB detent. All fourteen seven-gain presets match: Flat, Bass boost/reduce, Treble boost, Vocal, Rock, Pop, Electronic, Hip-hop, Jazz, Classical, Acoustic, Loudness, Small speakers.

Evidence: `CanonicalEqualizerContractTest wire/bounds/shapes/headroom/flat/mono cases`. Remaining: **R1.12/R1.13 panel/listening acceptance.**

### LyricsRepository

**adapted, R2.31 follow-up 15 November 2026.** Android `app/src/main/java/com/musicglass/personal/LyricsRepository.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/lyrics/LyricsSourceLadder.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/SyncedLyricsRepository.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/DesktopLyricsLookup.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/lyrics/LyricsHttpTransport.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/lyrics/DesktopLyricsSources.kt`.

Automatic eligible title/artist/positive duration; eight sources, timing tiers/rank, 15 s provider limit, 1 s word lead, 2 s rank-swap window, 100 ms watchdog, one timed-out word retry, plain last. Better/QQ/Kugou floor 0.8, Better normalized-artists/no-album retry, NetEase ten results/three candidates and verification checks, LRCLIB score/version/instrumental rules, anonymous YouTube. Ported Better keyless 401 as an answered cache miss; other sites 401 remain failures. Desktop has an LRCLIB tie prompt rather than arbitrary first-match. See cache/transport detail below.

Evidence: `LyricsHttpTransportTest (two copied BetterLyricsCacheTest scenarios); LyricsSourceLadderTest; LyricsVersionCheckTest; LyricsLoadPolicyTest; LyricsProductionTest`. **R2.31 implemented 15 November:** durable SHA-bound copies, seven-day expiry for every non-local network tier, cached upgrades, independent preferences and schema-16 compatibility. See [lifecycle status](downloaded-lyrics-status.md). R2.14 source choice/translations remain intact; owner acceptance remains held.

### OriginalAudioEngine

**adapted.** Android `app/src/main/java/com/musicglass/personal/OriginalAudioEngine.kt` at `93814acbcc769b9572810b586d8a2843e75a7350`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/DesktopOriginalAudioTransport.kt`.

Only successful approved YouTube /player JSON is filtered before extraction; search/browse/media/live/other hosts pass through. Desktop CIO/InnerTube replaces Android OkHttp pool/event wiring; count-only DRC telemetry. Desktop adds 8 MiB wire/decoded/filtered bounds, gzip/deflate handling and removal of invalid entity/content headers.

Evidence: `OriginalAudioEngineTest actual-client filtering/passthrough/compressed-body cases`. Remaining: **Live/current-provider/account-media checks remain separate acceptance, not inferred here.**

### OriginalAudioPolicy

**ported.** Android `app/src/main/java/com/musicglass/personal/OriginalAudioPolicy.kt` at `33c9ce0f71c1675d691bd068fdc0800b3c4b1b5d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/OriginalAudioPolicy.kt`.

Exact current algorithm except package: audio-only DRC flag or decoded drc=1 tags; retain compressed choices if all are compressed, otherwise drop only compressed copies/count them. Original/source-language tags/names/track IDs before bitrate; reject dub/descriptive/auto-dub, never guess English. Preserve nonaudio nodes in both arrays; remove unsafe HLS/DASH and SABR when no original established.

Evidence: `OriginalAudioPolicyTest all policy branches; OriginalAudioEngineTest`. Remaining: **Signed-in/live acceptance stays its existing tasks.**

### SettingsSound

**to do.** Android `app/src/main/java/com/musicglass/personal/SettingsSound.kt` at `60786c935060f8bc491a386bd250d20e6275f2fc`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/SettingsStage.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/CanonicalEqualizerPanel.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/host/SettingsStore.kt`.

Sound: blend switch/drawing/modes, enable on mode selection, whole-second 1–12 s plain slider only, variable Smart timing; boost dial/100–300%, normalization, end/all silence, reconnect/mute, EQ. Supported desktop controls are real; fresh 6 s by owner choice, all switches off. Android bento/haptics/edition gating are platform/design adaptation. File also contains Look/Lyrics previews, glass sliders, motion, contrast and haptics, not just Sound.

Evidence: `BlendConfigurationTest; SettingsStoreTest; DesktopSoundPolicyTest; OutputDeviceControlsTest`. Remaining: **R2.29/R2.21 missing sound controls; R3.2/R3.4 remaining settings/appearance layout; R2.14 lyric controls completed in Step 9. Do not claim whole-file parity from one tile.**

### SilenceWatch

**adapted.** Android `app/src/main/java/com/musicglass/personal/SilenceWatch.kt` at `55098ae9eff8e9cbe60a2c95772b0b851454cf5f`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/audio/SilenceWatch.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/audio/SilenceTailAnalysis.kt`.

−50 dBFS louder-channel RMS; 50 ms; 1,500 ms quiet; last quarter or 60 s; minimum saved 1,000 ms; seek slack 250 ms; tail reverb margin 300 ms. Disabled/paused/last/repeat-one/nonmusic/live/unknown/seek guards; caller guards active blend/sleep. Desktop fixed 48 kHz stereo Float32, nonfinite protection, content-rate accounting and final partial tail block adapt Media3 PCM16 flush/configure. Owner explicitly retained extra classical protection on 12 November; it is not in current Android skip rule.

Evidence: `SilenceSkipTest; SilenceMixerContractTest; SilenceAcquisitionTest; AnalysisSnapshotContractTest`. Remaining: **R1.13 recorded/native/listening. R1.12 real control inspection.**

### SmartTransition

**ported.** Android `app/src/main/java/com/musicglass/personal/SmartTransition.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/automix/SmartTransition.kt`.

Algorithm unchanged except LyricLine/model call adapter. 100 ms blocks, −50 dBFS, 60% outro/80% intro, body 75th percentile >=10 blocks, 300 ms tail; 3–12 s blend, 6 s fallback, <=8 s intro skip / 1 s lead; bass −26 dB / 1 s swap; beat/downbeat 0.35/0.3 and 2.5 s reach; four-bar phrase 1.5 confidence/downbeat 0.5; swap 0.5/hard 0.7. Vocal unknown-end cap 10 s, fit slack 1 s, 50 ms integration, clash one beat; tempo folds 1/2,2/3,1,3/2,2; echo gap>8%, ring 3 s. Trim −3..+1.5 dB, 10-block smoothing/taper, 3 s/400 ms reach and −70 dB floor.

Evidence: `SmartTransitionTest; BeatTrackerTest; BeatModelTest`. R2.30 supplies production facts/analysis integration; R1.13 renderer/corpus/listening remains held.

### TrackAnalysis

**adapted (R2.30, 14 November 2026).** Android `app/src/main/java/com/musicglass/personal/TrackAnalysis.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/automix/DesktopAutomixAnalysis.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/audio/SilenceTailAnalysis.kt`.

Android cached/local tail 45/64 s, head 30 s, old local tail <62 s refresh; 256 KiB header; VBR share*1.25+2 s; contiguous margin 3 s/minimum tail 10 s; no-fetch holes throw. First audio/previous-sync seek, known-duration fallback, PCM16, all-path release, <=200,000 decode turns; generic atShare window for later DJ/Sing. Windows FFmpeg leases add before/after hash, 2 s duration slack, four-hour Automix bound, 180 s acquisition/90 s decode/cancellation. R2.30 adds strict acquired sparse Smart head/tail snapshots; supported inputs no longer need complete files.

Evidence: `AnalysisSnapshotContractTest; SilenceAcquisitionTest`. R2.30 sparse Smart and completed-download priming are implemented. R2.25 DJ and R2.27 Sing own their file/window/preparation adapters; see their status ledgers and transition-integration-status.md. R1.13 acceptance remains held.

### BeatModel

**adapted.** Android `app/src/plus/java/com/musicglass/personal/BeatModel.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/automix/BeatModel.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/automix/DesktopBeatRuntime.kt`.

Same 22,050 Hz/FFT1024/hop441=20 ms, 128 Slaney bands 30–11,000 Hz, log1p(1000*x), reflected Hann /sqrt1024; Blackman sinc 0.95 cutoff, half-width16/cutoff, <=4096 phases; 1500-frame/six-border chunks, earliest overlap; positive peaks reach3/tie merge, >=4 beats, nearest-beat downbeats, median gaps/sigmoid confidence/15% steadiness. Owned desktop checked session replaces Context/assets singleton; D13 removes edition switching.

Evidence: `BeatModelTest approved front-end fixtures/fake logits; BeatTrackerTest fallback`. Remaining: **R1.13 real model/corpus/listening; no native inference acceptance claimed from fake logits.**

### EchoProcessor

**adapted.** Android `app/src/plus/java/com/musicglass/personal/EchoProcessor.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/automix/FloatEcho.kt`, `desktop/src/main/kotlin/com/musicglass/desktop/automix/DesktopTransitionRenderer.kt`.

0.55 feedback, 1500 ms maximum delay, 5000 µs cut, 200 Hz high-pass/6000 Hz low-pass, rising prior-bar send, song-frame position, bypass/clamp; incoming echo ramp 30 ms. Fixed 48 kHz stereo Float32 replaces Media3 PCM16 flush callbacks. Immutable renderer owns the cue through its lifetime and is dropped/reset on abort: Android nullable-cue ringing is not a separate production release path.

Evidence: `SmartTransitionTest with copied Android PCM echo oracle`. Remaining: **R1.13 audible/recorded acceptance.**

### OrtBeatLogits

**adapted.** Android `app/src/plus/java/com/musicglass/personal/OrtBeatLogits.kt` at `e5dee1b073aaa0c5c9e3dd8e965fab5a31c79b7d`. Desktop: `desktop/src/main/kotlin/com/musicglass/desktop/automix/DesktopBeatRuntime.kt`.

Same spect [1,frames,128], beat/downbeat outputs; telemetry off, two intra-op threads, ALL optimization, 30 s termination. Desktop additionally validates 1..1500 frames, finite data/output shape, approved 4,655,416-byte model SHA, interruption and <=35 s close. Android SystemClock/Log and static watchdog are owned-platform substitutions.

Evidence: `BeatModelTest front-end/fake-runtime contract; DesktopBeatRuntime source review`. Remaining: **R1.13 real bundled model, corpus/listening; no runtime/model download.**

## Additional architecture and cache details

**Crossfade duplicate-tail constants are Android-specific:** six 16 ms linear handoff steps (two copies of A), <=120 ms continuity cutoff; ±80 ms alignment with ±20 ms hysteresis, 0.95/1.05 correction and 200 ms dwell; 25 s readiness; 750 ms ahead seek / 3 s timeout; 14 s alignment with initial 2 s settle; 15 s stall bounds, 200/1,000 ms monitor and 12 s preload. Desktop has one A decoder and a shared sample/hardware clock, so these are not applicable, not permission to omit repeat-one/short-track/live/all-sleep guards. Eligibility and production facts are R2.30. Both architectures retain gain ownership, smooth cancellation and immutable active plans.

**Lyrics automatic/transport rules reviewed:** public metadata only/no account cookies; body <=1,000,000 bytes, query fields <=220 characters; per-endpoint queues 400 ms apart, host-wide 429, retry-after 1 s–one day, low quota <=5, reject waits >30 s. Android network client 5/8/10 s connect/read/call is adapted to CIO 8/15/15 s bounded by the same 15 s source budget. Desktop enforces HTTPS/approved paths/no auth headers and bounded gzip/deflate beneath InnerTube; no new source/host was added.

Android additionally has downloaded lyrics first, cached upgrades/guest verification, 12 h word/version markers, five-minute negative cooldown bounded at 100 keys, hierarchy-v4 recording identity, seven-day network-cache lifetime, 80 JSON/80 retry-file cap, eight active entries and 32 recently heard documents. Desktop uses scoped SQLite raw documents/preferences (5,000 rows per scope), local TTML/LRC/TXT sidecars, actor/generation ownership and a 12 h checked timestamp. Local sidecar precedence and stale offset/scope/upgrade behavior are tested. **This does not establish downloaded-lyrics retention or seven-day network expiry**: those remain R2.31. Step 9 / R2.14 subsequently implemented source choice/miss/unreachable, transient manual answers and translation UI, with compatibility tests for these raw rows ([status](lyrics-translations-status.md)). Different file/SQLite schemas require explicit compatibility evidence, not a count-only claim.

## Named remaining work

| ID | Files | Done when / reason separate |
|---|---|---|
| R2.29 / PLAN 7.11 | DesktopDualDeckMixer, decoder/audio contract/worker, SettingsStore/SettingsStage, new tests; native code only after its required gate | Owner approved a separate all-silence task. Android-equivalent skip accounting, off-by-default durable control, timing/seek/history/queue invariants and PCM tests pass, headless controls/lane pass; audible acceptance stays R1.13. Larger than an audit constant fix. |
| R2.30 / PLAN 7.12 | host source metadata/transition hints, automix analysis/cache leases, DesktopDownloads, DesktopDualDeckMixer | Explicit repeat-one, short-track, all-sleep, live/video eligibility; real track numbers reach album-order checks; acquired sparse Smart head/tail and download priming without fetching; model-vs-light/cancellation/immutable-plan/allocation checks pass. Spans several state machines, not safe to disguise as a small port. Android duplicate-tail synchronization is excluded for the reason above. |
| R2.31 / PLAN 8.8 | DesktopDownloads, SyncedLyricsRepository, DesktopLyricsLookup, desktop-data lyrics/download stores | Downloaded lyrics survive network-cache eviction and reopen, content-bound offline reads and cached upgrades work without network; seven-day network expiry preserves fallback/preferences; explicit desktop bound/Android 80-file mapping and cross-schema/cross-scope tests pass. Existing 5,000-row persistence is not relabeled equivalent. Source choice/translations closed under R2.14; these download/expiry gaps remain. |

R2.21, R2.25/R2.27 and R3.2/R3.4 already name the other outstanding features/design work; no duplicate implementation was started.

## Verification and holds

**23 focused suites / 153 tests pass, zero failures/skips**, receipts `artifacts/desktop/r2-10-focused.json` and `r2-10-focused.log`. An early new coroutine-test initialization failure (JUnit requires Unit return) was rerun alone and corrected; no assertion weakened and no known flake accepted. The first lane found seven PresentedPlaybackHostTest cases whose shared fixture inherited the new fresh-user default while its hardware-frame expectations require a two-second overlap. A case was rerun alone and reproduced the failure; the fixture now explicitly selects two seconds, without changing its timing/ownership assertions. Its **seven-case isolated suite rerun passes** (`artifacts/desktop/r2-10-presentation-fixed.log`), giving **160 focused checks** in total; final lane receipt follows below. No test is accepted as a flake.

No screen code changed. Focused actual offscreen output controls cover the existing UI; no visible window or gallery acceptance is claimed. No `riff_audio.cpp`, `app/`, dependency, model, network host, sign-in, credential or online account write changed.

**R1.13 held:** nativeAudioTest, nativeBackgroundTest, endpoint-opening acceptance; recorded Automix/echo/beat/silence pairs, actual lyrics timing, per-device plain/blend loopback at unchanged 0.65, queue/eight-hour soak, physical endpoint switching/OEM effects, full-mixer JFR. **R1.12 held:** actual screen, chooser/clipboard/large-text inspection. Never substitute generated PCM or an idle worker for listening/physical evidence.

Register coverage: **290 source files, zero missing rows, 108 unfinished** after this audit. Drift watch: **93 pairs**, only the two pre-existing ArtworkMath/DesignTokens/RiffApp warnings; receipt `artifacts/desktop/r2-10-drift.json`.

**Final desktop lane: PASS_LOCAL.** Compile, unit and provider-jvm pass; **125 suites / 678 tests, zero failures/skips**. Receipts: `artifacts/quality/lanes/r2-10-desktop-final/lane-summary.json` and `desktop-unit.json`. The earlier lane receipt (`r2-10-desktop/`) retains its 671-pass/seven-failure result; failures were fixed, not reclassified as flakes.

## R2.29 follow-up, 14 November 2026

The historical missing-all-silence notes above are resolved by PLAN 7.11: [implementation, oracle/PCM/host/backup/UI/desktop lane receipts](all-silence-status.md). AudioBoostSettings is now adapted; SettingsSound still retains R3.2/R3.4 layout work and transition/analysis integration remains R2.30. Android uses its default Media3 1.11.1 processor, with 100 ms candidate ring, 20% retained quiet, two-second maximum and PCM16 threshold 1024. Desktop uses those rules on Float32 mixed audio and maps retained ranges to both source timelines; master mute does not create silence candidates. End-silence classical protection is unchanged. No native edit or fresh audible acceptance was needed to implement the headless task; R1.13 remains held.

## R2.30 implementation, 14 November 2026

[Transition integration status](transition-integration-status.md) closes the historical R2.30 eligibility/source-fact/sparse-analysis/priming gaps above. The owner approved the metadata-only native extension; actual file tags, probe and mixer album order survive unknown refreshes. Android’s actual short/late/preparation rules are in the real shared-clock mixer; repeat-one, active sleep and newly ineligible facts cancel through owned ramps while preserving the next entry. Active mode/length remain immutable. Acquired head/tail snapshots and verified-download leases never fill holes. Smart keeps a beat-free light view and cannot overwrite learned cache; model-kind fingerprinting prevents older fallback labels from masquerading as verified model beats. The four R2.30 register rows are adapted (Context/power-service/synchronization ownership is platform-specific). 359 focused cases, 13 decode-only codec cases and two real sparse probes pass; final post-approval desktop lane PASS_LOCAL (1,147 tests / 229 suites, zero failures/skips; compile/provider-jvm PASS) is recorded in the status ledger. R1.13 screen/listening/recorded/JFR/soak holds remain; R2.31 and Phase 3 are not started.

## R2.31 implementation follow-up, 15 November 2026

The cache/transport comparison and R2.31 task row above describe the 12 November gap. [Downloaded-lyrics status](downloaded-lyrics-status.md) closes that implementation gap: 80 disposable SQLite rows per scope, each at most 2 MiB UTF-8 (raw text plus JSON metadata), seven-day expiry, independent 80 completed retry markers and 100 five-minute metadata-specific misses. This is an explicit adaptation of Android's 80 one-MB JSON files, not the old 5,000-row policy relabeled equivalent. Durable downloads are separate, bound to the Complete receipt's audio SHA-256; preferences survive eviction/removal and cached upgrades. Existing eight active manual-choice entries remain R2.14; a second Android 32-document object cache is unnecessary over bounded SQLite documents and the existing presentation owner. Download completion/startup scans use the existing lyric destinations/fields with one 50-second-bounded library-owned lookup and verified-file leases. No new host/library, account access, window, audio or native change. SettingsSound remains R3.2/R3.4; owner acceptance is deferred until after Phase 3 implementation/headless completion.
