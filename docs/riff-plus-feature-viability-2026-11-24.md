# Riff+ feature ideas: viability, work and size

24 November 2026. The owner picked ten ideas for Riff+ from a longer list (1, 2, 3, 9, 10, 14, 16, 18, 19, 20) and asked how viable each is, how much work each takes and how much each adds to the app. Nothing here is built.

**Owner's update (24 November 2026):** the stem mixer (2) is dropped, and lyric timing (1) and lyric translation (16) are English only. This report now covers the other nine with those limits; 9 and 10 stay on Sing's 2-stem model.

## How to read the numbers

- **Size** is what the Riff+ APK grows by. Riff+ 0.30.0 is 123 MiB (measured: `artifacts/release/0.30.0/riff-plus-0.30.0.apk`), of which Spleeter 2 stems is 75 MiB and the beat model 4.4 MiB. ONNX Runtime 1.31.1 (arm64 only) is already in Riff+, so a new ONNX model costs only its own file. Riff (the free edition) grows by nothing for any of these: all ten are Plus-only.
- **Model sizes are estimates** from each model's parameter count (about 4 bytes a parameter at full precision, 1 at int8). Each would be measured before it is chosen, as the beat model was.
- **Work** is focused implementation days, tests included, before the owner's phone checks and listens. They are estimates from how long similar Plus features took (Sing, the equalizer, the DJ order, M4A export), not promises.
- **Coverage.** Riff's standing rule is that analysis reads only audio already on the phone: a download, a phone file, or a streamed song the player has loaded whole into the cache. Nothing is streamed just to be analysed (no hidden mass streaming, `DjAnalysis.kt`). Several ideas below are limited by that rule; the report says where.

## Summary

| # | Feature | Viable? | Work | Size added | Owner decisions needed |
|---|---|---|---|---|---|
| 18 | Night mode (compressor) | Yes, low risk | 2–4 days | 0 | None |
| 9 | Vocal clarity | Yes, on prepared songs | 2–3 days | 0 | None |
| 20 | Ringtone and clip maker | Yes | 4–6 days | 0 | None |
| 19 | Sleep queue | Yes, best with 3 | 4–6 days | 0 | None |
| 1 | Timing plain lyrics (English only) | Yes | 10–15 days | +90 MiB | None |
| 3 | "Sounds like this" and mood | Yes, on songs on the phone only | 7–10 days | 0 to +5 MiB | Model or no model |
| 14 | Running mode | Partly: few songs have a known tempo | 8–10 days | 0 | A new permission |
| 10 | 3D sound from stems | Weak with 2 stems; taste is uncertain | 6–8 days | +1 MiB | A listen before it ships |
| 16 | Lyric translation (into English) | Yes, the heaviest | 12–18 days | about +17 MiB per source language | Source languages, engine, possibly the native gate |

**All nine with the recommended options:** about +182 MiB (1 +90, 3 +5, 10 +1, translation into English from five languages +86); Riff+ would go from 123 MiB to about 305 MiB. Each source language for 16 is about 17 MiB, so one language makes it about +113 MiB in all (about 236 MiB).

**Total work:** about 55–75 days for all nine, before phone checks.

## The quick wins (no size, little risk)

### 18. Night mode

A gentle compressor that lifts quiet passages and holds back loud ones, for late listening or a noisy room.

- **How:** an `AudioProcessor` beside `EqualizerProcessor.kt` and `EchoProcessor.kt`, chained through `PlusAudioEffects.kt`. Threshold, ratio and makeup gain from three presets (Light, Medium, Strong), with a slow attack and release so music doesn't pump. ReplayGain peaks (`ReplayPeak.kt`) already give each song's loudness, so the makeup gain cannot clip.
- **Alternative:** Android's own `DynamicsProcessing` effect (API 28, so on every supported phone). It adds less code, but its behaviour varies by phone and it cannot be tested on the JVM. The own processor is preferred.
- **Limits:** as with the equalizer, it does not apply while casting, since the receiver plays the audio.
- **Work:** 2–4 days. **Size:** 0.

### 9. Vocal clarity

Raise the singer slightly (a few dB) above the band, for hard-of-hearing listeners or noisy places.

- **How:** Sing already keeps each prepared song's instrumental, and the vocals are the song minus the instrumental, so the vocal stem costs no extra storage or model run. `SingProcessor` today swaps in the instrumental; Vocal clarity mixes the song and the instrumental at a chosen ratio instead (vocals up by 3, 6 or 9 dB), using the same frame-for-frame path, so lyrics, seeking, speed and pitch stay as they are.
- **Limits:** only songs prepared for Sing. A no-model fallback for every other song is a presence boost (around 1–4 kHz) on the mid channel, weaker but always available.
- **Work:** 2–3 days, both paths. **Size:** 0.

### 20. Ringtone and clip maker

Cut a section of a song to its own file, with the chorus suggested.

- **How:** the trimming follows `M4aExport.kt`. AAC is copied frame for frame with `MediaExtractor` and `MediaMuxer`, so nothing is re-encoded; Opus is converted with the phone's encoder after the same quality warning. Tags and cover are written as in export. The chorus is suggested from the song-structure reader's cues (`SongStructureReader.kt`) or, without them, from the most repeated lines of the synced lyrics. A waveform with two handles sets the exact range, with a preview and a fade in and out.
- **Setting it as the ringtone:** the file is saved to the phone's Ringtones folder through MediaStore, and Riff opens the system ringtone picker. Setting it directly would need the Modify system settings permission, which Riff avoids.
- **Limits:** downloads and phone files, the same rule as export.
- **Work:** 4–6 days. **Size:** 0.

### 19. Sleep queue

A queue of calm songs, then a fade that ends at a natural break, not mid-line.

- **How:** builds on `SleepTimerController.kt` and the existing fade and Stop after this song.
  - **Picking calm songs:** low loudness, slow tempo and low energy from the analysis already kept (DjAnalysis, structure reader), weighted towards songs you play often. With 3, the mood tags pick much better.
  - **Fading at a break:** the structure reader's phrase ends for analysed songs, the next gap in synced lyrics for others (lyrics cover far more songs), and the song's end as the last resort.
- **Limits:** without 3, calm-song picking only works on analysed songs (downloads and fully cached streams). For a mostly streamed library, the fallback is YouTube Music's own Sleep and Chill mood lists, which Riff reads like any other page; nothing is written to the account.
- **Work:** 4–6 days. **Size:** 0.

## The model features

### 1. Timing plain lyrics on the phone

When a song has only plain lyrics, time them on the phone so the synced, line-by-line view works.

- **How:** forced alignment. A speech model that outputs letters (CTC) runs over Sing's vocals, and a Viterbi pass in Kotlin places the known lyric text along that output, giving each line and word a start. Aligning known text is much more reliable on singing than transcribing it. The result is stored as LRC beside the lyrics cache and marked "Timed on this phone". The lyric offset control already lets the listener nudge it.
- **Model:** wav2vec 2.0 base fine-tuned for English (Apache 2.0, 95 M parameters): about 90 MiB at int8, one ONNX file, a single forward pass with no decoding loop, so it fits the bundled runtime.
- **English only (owner, 24 November).** A song whose plain lyrics are not English is left as it is. A simple check (mostly Latin letters, common English words) decides, so the model is never run on lyrics it cannot place.
- **Steps per song:** Sing's separation (already there), then alignment, which should take seconds to a minute on the phone but has not been measured.
- **Coverage:** songs Sing can prepare, and only when synced lyrics are missing.
- **Work:** 10–15 days, including the accuracy trial against songs that do have synced lyrics. **Size:** +90 MiB.

### 3. "Sounds like this" radio and mood tags

Find songs on the phone that sound like the one playing, and tag songs by mood and energy.

- **Option A, no model (0 MiB):** compare the tempo, key, loudness, energy and harmony already measured by DjAnalysis and the structure reader. This finds songs that mix well together but cannot tell genre or mood apart.
- **Option B, a small audio-embedding model (about 5 MiB, recommended):** an open model such as PANNs MobileNet (MIT) or YAMNet (Apache 2.0) turns 10 seconds of audio into a vector, and songs whose vectors are close sound alike. Mood and energy come from a light classifier on top. Each song keeps a 2 KB vector, so 1,000 songs need 2 MB. Essentia's music models are better at genre and mood but are licensed CC BY-NC-ND, so they are left out. LAION's CLAP is better still but about 600 MiB.
- **Coverage:** this is the main limit. Only songs on the phone (downloads, phone files and songs played whole) can be analysed, so the radio draws from your library, not all of YouTube Music. YouTube Music's own radio already covers streams. Analysis runs in the idle-time pass downloads already get (Automix 2.7).
- **Work:** 7–10 days for option B. It also improves 19 (calm picks) and Automix's DJ order.

### 16. Lyric translation on the phone

An English line under each lyric line, offline, beside the existing romanized lyrics. English only (owner, 24 November): lyrics are translated into English and never into other languages, and English lyrics are left as they are.

- **The engine is the hard part:**
  - **Firefox Translations / Bergamot models** (MPL 2.0): about 15–20 MiB per language direction, good quality, made to run on phones. Their engine is native C++ (bergamot-translator), which is the **native gate**. Running these models in the bundled ONNX Runtime instead is possible but unproven and would need a trial first.
  - **Opus-MT models** (CC BY 4.0) run in ONNX Runtime, but each direction is about 75 MiB at int8, so five languages would be about 375 MiB.
  - **Google ML Kit translation** is a small library, but it downloads each language's model from Google at first use. That breaks Riff+'s bundle-the-models rule and adds a new host, which is an owner gate.
  - **Meta's NLLB** covers 200 languages in one model, but it is about 600 MiB at int8 and licensed non-commercial.
- **Recommended:** Bergamot models into English, one per source language the owner listens to (about 17 MiB each). A tiny language identifier (about 1 MiB) picks the model, and lyrics in a language without one are left as they are.
- **Quality:** lyrics are poetry and slang, and machine translation of them reads stiffly. It would be labelled as machine translated and be off by default.
- **Work:** 12–18 days, more if the native engine is built. **Size:** about +17 MiB per source language, plus 1 MiB.

## The ones with real doubts

### 14. Running mode

The phone's step sensor sets a target tempo; Riff plays songs near it and nudges their speed to match, blending between them with Automix.

- **How:** Android's step detector gives cadence (often 150–180 steps a minute). Songs within about 8 % of that tempo (or half or double it) are queued and nudged with the existing playback speed, which keeps the pitch.
- **Doubts:**
  - **Few songs have a known tempo.** Tempo is measured only for analysed songs (downloads, phone files) and, for streams, from the end Automix measured. A mostly streamed library would offer few matches until those songs have been played.
  - **Automix has not been checked at speeds other than 1.0.** Its beat timing would need checking with the speed nudged.
  - **A new permission.** The step sensor needs the Physical activity permission (`ACTIVITY_RECOGNITION`), asked only when running mode is first turned on.
  - **Checking needs a real run** with the phone.
- **Work:** 8–10 days. **Size:** 0.

### 10. 3D sound from stems

Place the parts of a song around the listener on headphones: the voice in front, the instruments spread around.

- **How:** each stem is filtered with a head-related transfer function (HRTF) for its position, in a new `AudioProcessor`. A free HRTF set (for example SADIE II, Apache 2.0) is under 1 MiB.
- **Doubts:**
  - **With 2 stems it is thin:** voice in front, everything else widened around it. With the stem mixer dropped, that is all it can do, so it is closer to a wide-stereo effect than real 3D.
  - **Battery:** real-time filtering of two stems costs CPU. That is fine for headphones at home but worth measuring.
  - **Taste:** "3D" effects divide listeners, and separation artefacts are easier to hear when parts are moved apart. It should not ship before an owner listen.
  - **Android's Spatializer** (API 32+) only handles multichannel audio on certain phones, so it is not used.
- **Work:** 6–8 days. **Size:** about +1 MiB.

## Suggested order

1. **18, 9, 20, 19:** about three weeks together, nothing added to the APK, little risk.
2. **1:** English lyric timing, which most people would notice.
3. **3:** it makes 19 and the DJ order smarter.
4. **14 and 10:** after a check that enough songs have a tempo (14) and an owner listen (10).
5. **16** last, once the source languages and the engine are chosen.

## Decisions for the owner

1. **16:** which languages should be translated into English? Each costs about 17 MiB.
2. **16:** Bergamot's native engine (the native gate), a trial of its models in ONNX Runtime, or ML Kit's downloaded models (a new host)?
3. **3:** a small model (about 5 MiB), or none?
4. **14:** is the Physical activity permission acceptable?
5. **Licences:** the report leaves out every non-commercial model (MMS, Essentia's, NLLB). Keep that rule?
