# Riff+ feature ideas: viability, work and size

24 November 2026 (updated 26 November 2026). The owner picked ten ideas for Riff+ from a longer list (1, 2, 3, 9, 10, 14, 16, 18, 19, 20) and asked how viable each is, how much work each takes and how much each adds to the app.

**Owner's updates (24–26 November 2026):**
- Dropped on 24 November: the stem mixer (2) and lyric translation (16); 9 and 10 stay on Sing's 2-stem model.
- **Shipping in 0.40.0:** Night mode (18), Vocal clarity (9), Sleep queue (19), Ringtone and clip maker (20), "Sounds like this" and mood tags (3, using the bundled 4.75 MiB Apache-2.0 YAMNet int8 ONNX model), 3D sound from stems (10, owner listened and approved), Running mode (14, owner approved `ACTIVITY_RECOGNITION`), and the 16-colour / 16-design / Match artwork / Custom appearance update (see [the implementation plan](phone-plan-after-0.40.0-2026-11-24.md)).
- **Left out of 0.40.0:** Timing plain English lyrics (1): its 25 November trial failed, so `wav2vec2` stays unbundled and the engine stays inactive.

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

**All eight with the recommended options:** about +96 MiB (1 +90, 3 +5, 10 +1); Riff+ would go from 123 MiB to about 220 MiB.

**Total work:** about 43–62 days for all eight, before phone checks.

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

**Corrected 24 November:** Riff already has Set as ringtone (`Ringtone.kt`, both editions): Whole song or A part, a preview, and the ringtone set directly with Android's Modify system settings access. An earlier version of this section treated the feature as new; this one builds on what exists. It also fails for Opus downloads (WebM files), which [the phone plan](phone-plan-after-0.40.0-2026-11-24.md) fixes first in its Phase 0.

- **Chorus first:** the part starts on the chorus, from the song-structure reader's cues (`SongStructureReader.kt`) or else the most repeated lines of the synced lyrics.
- **Waveform:** two handles on a waveform set the exact range, with the existing preview.
- **Fade:** an optional fade in and out, re-encoded to AAC as M4A export does.
- **Save a clip:** saves the part as a file the user chooses, without setting it as the ringtone.
- **Limits:** downloads and phone files.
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

## Appearance: more colours, icons and tiles (owner's picks, 24 November 2026)

The owner chose these from two mockups and a checklist. They extend Riff+'s Feature 21 (`Appearance.kt`, `LauncherIcons.kt`, `scripts/appearance/generate_icons.py`).

- **Accent colours (16):** today's Rose, Violet, Blue, Teal, Green, Amber, Coral and Silver, plus Crimson, Orange, Lime, Mint, Sky, Indigo, Magenta and Gold. Each new colour needs a partner colour for the two-colour designs (D, H and Duotone), as today's have. Mockup values (icon colour, partner):
  - Crimson `#E5484D`, Amber
  - Orange `#F7801F`, Blue
  - Lime `#9BCB2E`, Violet
  - Mint `#2FCF9A`, Rose
  - Sky `#2FB3E8`, Orange
  - Indigo `#5865F2`, Mint
  - Magenta `#D946C8`, Sky
  - Gold `#CFA43A`, Indigo
  - Each also needs a lighter app accent readable on Riff's dark surfaces, as `AccentPreset.ui` gives today's.
- **Special accents (2):**
  - **Match artwork:** the app's accent follows the playing song's cover, and the launcher icon keeps the colour last chosen.
  - **Custom:** any colour for the app's accent, and the icon uses the nearest of the 16.
  - Both change only the app's accent, because a launcher icon must exist in the APK ahead of time.
- **Icon styles (7):** A ribbons and plus, C coloured tile, D crossed pair (today's three), plus E outline, F light tile, H duo and I ink. G (disc) was not picked.
- **Tiles (9):** Split, Horizon, Deep, Pastel, Stripes, Dots, Duotone, Corner and Ring. Spotlight, Frame and Waves were not picked.

**Size and count.** 16 designs (7 styles and 9 tiles) in 16 colours make 256 launcher icons, up from 24. Each is a generated vector foreground, an adaptive-icon file, a launcher alias in the manifest and a launch-screen theme. That is about +1 MiB to Riff+ at most, and nothing to Riff.

**Work.** About 6–9 days:
- **Generator:** extend it with the new designs and colours (2–3 days).
- **Settings:**
  - The design picker shows the 16 designs in one grid, beside the colour picker.
  - Match artwork follows the existing artwork-wash colour.
  - Custom uses a colour wheel and the nearest-preset match.
  - About 3–4 days.
- **Launcher switching and checks:** switching now runs over 256 aliases, checked on the phone for speed. Stripes and Dots are checked at home-screen size (1–2 days).

**Open before building.** Whether styles and tiles share one design picker (the plan above) or stay separate.

## Suggested order

1. **18, 9, 20, 19:** about three weeks together, nothing added to the APK, little risk.
2. **1:** English lyric timing, which most people would notice.
3. **3:** it makes 19 and the DJ order smarter.
4. **14 and 10:** after a check that enough songs have a tempo (14) and an owner listen (10).

## Decisions (resolved 25 November 2026)

1. **3 ("Sounds like this"):** bundled Apache-2.0 YAMNet int8 ONNX (4.75 MiB); ships in 0.40.0.
2. **14 (Running mode):** `ACTIVITY_RECOGNITION` approved for Riff+ only; ships in 0.40.0.
3. **10 (3D sound):** owner listened and approved; ships in 0.40.0.
4. **1 (Timing plain lyrics):** left out of 0.40.0 after the 25 November trial failed.
5. **Appearance:** one combined 16-design picker alongside the 16 colours, Match artwork and Custom; ships in 0.40.0.
6. **Licences:** non-commercial models remain excluded.
