# Phone plan (moved into 0.40.0 except lyric timing)

24 November 2026 (updated 26 November 2026). Originally written as the phone's plan for the version after 0.40.0, **every phase here except Phase 4 (timing plain English lyrics) now ships in 0.40.0 (version code 37)** on the owner's decision of 25–26 November 2026. Phase 4's engine is wired behind the unbundled model and stays inactive/left out of 0.40.0 after the 25 November trial failed. The desktop's matching plan is Phase 15 of the desktop app's `PLAN.md` (branch `desktop/foundation`). Sizes, work estimates and the reasoning for each feature come from [the Riff+ viability report](riff-plus-feature-viability-2026-11-24.md), which this plan follows.

## Scope

| Phase | What | Editions | Size added | Status / target |
|---|---|---|---|---|
| S | Settings in eight sections | Riff and Riff+ | 0 | **Ships in 0.40.0** |
| 0 | Set as ringtone fails on Opus downloads | Riff and Riff+ | 0 | **Ships in 0.40.0** |
| 1 | Riff opens again after it updates itself | Riff and Riff+ | 0 | **Ships in 0.40.0** |
| 1b | Remove the 1-minute mobile-data loading cap (load whole songs on mobile data too) | Riff and Riff+ | 0 | **Ships in 0.40.0** |
| 2 | Night mode (18), vocal clarity (9), sleep queue (19), ringtone and clip maker (20) | Riff+ | 0 | **Ships in 0.40.0** |
| 3 | More colours, icon styles and tiles; Match artwork and Custom accents | Riff+ | under 1 MiB | **Ships in 0.40.0** |
| 4 | Timing plain English lyrics on the phone (1) | Riff+ | about 90 MiB | **Excluded from 0.40.0** (deferred; engine wired, model unbundled) |
| 5 | "Sounds like this" radio and mood tags (3) | Riff+ | 4.75 MiB (YAMNet int8 ONNX) | **Ships in 0.40.0** |
| 6 | 3D sound from stems (10), running mode (14) | Riff+ | under 1 MiB | **Ships in 0.40.0** |
| 7 | The laptop edits the phone's queue (the touch remote reversed) | Riff and Riff+ | 0 | **Built into 0.40.0** (inactive/hidden behind `wifiSyncShown` and `reverseTouchRemoteEnabled` until desktop ships) |
| 8 | One full PR lane, sizes and the release | both | none | **Done for 0.40.0** |

Dropped by the owner on 24 November: the stem mixer (2) and lyric translation (16). Do not plan or resume them.

## Rules

- **Editions:**
  - Shared code stays in `app/src/main`.
  - Plus-only code, models and rules go in `app/src/plus`, with neutral seams in `app/src/riff`.
  - Riff's APK stays as small as possible. Nothing in Phases 2 to 6 reaches it.
- **Checks:**
  - Focused compile and tests per phase, for both editions (`compileRiffDebugKotlin`, `compilePlusDebugKotlin`, the phase's tests).
  - One full PR lane in Phase 8 (`python scripts/quality/verify.py --lane pr`), as for 0.30.0 and 0.40.0.
  - Sizes are measured once, in Phase 8.
- **Phone:**
  - The owner's phone runs the real Riff+. Phone checks use a test package only, installed after the aapt2 check and removed afterwards.
  - Media volume stays at 0. No taps on the full player without a plan.
- **Analysis:** only audio already on the phone is analysed (a download, a phone file, or a song the player loaded whole). Nothing is streamed just to be read.
- **Gates:** new libraries, new hosts, new permissions and models outside MIT, Apache, BSD or MPL licences need the owner's word first.
- **Plan drift:** if the code or a measurement disagrees with this plan, change the plan in the same commit and say why.

## Phase S: Settings in eight sections (ships in 0.40.0)

**Owner, 24 November 2026: in 0.40.0.** This is the one phase of this plan that ships in 0.40.0 itself; the rest follows it.

**Why.**
- Wi-Fi sync ships in 0.40.0 and is reached only from About → Diagnostics (`DiagnosticsScreen.kt`), where nobody looks to pair a laptop.
- Sound already holds about nine controls, and Phases 2 and 6 add five more.
- The opening page lays out the section tiles two per row (`tiles.chunked(2)`, `SettingsScreen.kt`), so eight tiles make four even rows.

**The eight sections, in this order:**

| Section | Holds | New or changed |
|---|---|---|
| Sound | Equalizer, Normalize volume, Volume booster and its level | Changed: keeps only what shapes the sound. Later: night mode, vocal clarity, 3D sound |
| Playback | Between songs (none, crossfade, Smart, Automix) and its length, Analyse ahead, Skip silence at the end, Skip all silence, Pause on mute | New, from Sound. Later: sleep queue, running mode |
| Devices | Wi-Fi sync (paired laptops, the switch, the touch remote card), Resume on Bluetooth | New. Wi-Fi sync leaves Diagnostics; Resume on Bluetooth leaves Sound |
| Look & feel | Unchanged | Riff+ only: the Appearance entry tile at the top shows the current icon and colour. Appearance stays its own page, in `app/src/plus` |
| Lyrics | Unchanged | |
| Downloads & data | Unchanged | |
| Library & privacy | Unchanged; Scrobbling stays here, since it sends listening data to an online service | |
| About | Unchanged except that Diagnostics no longer links to Wi-Fi sync | |

**Rules.**
- **Moves only.** No setting changes its key, default or behaviour, so nothing a user set is lost. The tests check the keys.
- **Cast stays in the player.** It has no saved settings, so Devices does not list it.
- **Quick switches:** the four quick switches on the opening page (Automix/Blend, Boost, Data saver, Haptics) stay unchanged.
- **Search:** each tile's keywords move with its settings (`settings_keywords_*`), so searching "crossfade" finds Playback and "laptop" finds Devices.
- **While Wi-Fi sync is still hidden** (`wifiSyncShown` is debug-only until the desktop passes its checks), Devices shows only Resume on Bluetooth. The tile ships either way.
- **Strings:** no apostrophes or contractions.

**Files.**
- `ShellNavigation.kt`: `SettingsSection.Playback` and `SettingsSection.Devices`. The old routes still land, so a deep link to `settings_sound` that meant crossfade opens Sound, one tap from Playback.
- `SettingsScreen.kt`: the two new tiles, their icons, colours and keywords.
- `SettingsSound.kt` / `SettingsSections.kt`: move the Playback rows into a `PlaybackSection`, and Wi-Fi sync and Resume on Bluetooth into a `DevicesSection`. Each file stays under 700 lines, so add a new `SettingsPlayback.kt` if needed.
- `DiagnosticsScreen.kt`: remove the Wi-Fi sync link.
- `LookSection`: the Appearance entry tile, through the existing Riff+ seam (a neutral one in `app/src/riff`).
- `strings.xml`: the titles and keywords.

**Tests.**
- Settings navigation tests:
  - eight tiles in four rows;
  - each tile opens its page;
  - each moved setting is on its new page and not on its old one;
  - the keys are unchanged;
  - search finds the moved settings by their old words.
- Update screenshots and journey tests that open Sound for crossfade or Diagnostics for Wi-Fi sync.
- Focused compile and tests on both editions.

**Phone check.** Screenshots of the opening page and the three changed pages, in both editions, on the test package.

**Release notes.** A line under "The look" in [the 0.40.0 notes](release-notes-0.40.0.md) when it is done.

**Work.** 1–2 days.

## Phase 0: Set as ringtone fails on Opus downloads

**The bug (found 24 November).** Set as ringtone says "Riff couldn't copy the song to Ringtones. Check the free space, then try again." for most downloads, in both editions. The free space is not the cause:

- Most YouTube Music downloads are Opus in a WebM file.
- `ringtoneMime("webm")` gives `audio/webm` and `ringtoneExtension` gives `.webm` (`Ringtone.kt`).
- `ringtoneCopy()` inserts that into `MediaStore.Audio.Media`, and Android's media provider refuses it, because it lists `.webm` as video. On an API 33 emulator, with `Ringtone.kt`'s exact values:
  - `audio/webm` with `.webm` throws `IllegalArgumentException: Unsupported MIME type audio/webm`.
  - `audio/mp4` with `.m4a` works, so AAC downloads are fine.
  - `audio/ogg` with `.ogg`, `audio/opus` with `.opus`, and `audio/x-matroska` with `.mka` are accepted.
- `RingtoneDialog.set()` catches every exception without logging it, and any failure shows the same free-space message.
- `RingtoneTest` covers only the cut arithmetic and file names, so no test reached `ringtoneCopy()`.

**Fix.**

1. **Opus goes into an Ogg file, `audio/ogg`, `.ogg`.**
   - Android's own `MediaMuxer` writes Ogg Opus (`MUXER_OUTPUT_OGG`, API 29, below Riff's floor of 31).
   - `cutAudio` remuxes the Opus packets for both Whole song and A part, with no re-encoding and no quality loss. Today Whole song copies the WebM bytes.
   - The app's own `WebmAudioWriter` stays for anything else that uses it.
   - `.mka` (`audio/x-matroska`, the same bytes as the WebM) is the fallback if a phone's muxer refuses Ogg. It is used only if the device test shows that.
2. **`ringtoneMime` and `ringtoneExtension` name only types `MediaStore.Audio` accepts.** A test lists them.
3. **Failures say what went wrong.**
   - The dialog keeps the reason (`RingtoneFailure`: not downloaded, unreadable, refused by Android, no space, not writable) and logs it to the diagnostic log without the title.
   - The free-space line is shown only for a real out-of-space failure (`ENOSPC`, or less than the copy's size free). Other failures say "Riff couldn't save this song as a ringtone."
4. **Copies already made are kept.** A song copied before under `.m4a` keeps its entry in `ringtone_copies`; nothing earlier succeeded for WebM, so there is nothing to migrate.

**Tests.**
- **Unit:** the MIME and extension table, and the failure-to-message mapping.
- **Device test on an API 33 emulator** (a new `androidTest`, test package only):
  - `ringtoneCopy()` inserts an Opus download, a part of it, and an AAC download.
  - Each is read back through `MediaStore` and played by `MediaPlayer` for 1 s at volume 0.
  - Each is removed afterwards.

**Phone check.** On the test package, set and then restore the ringtone with one Opus download (whole and a part) and one AAC download. The phone's ringtone is put back at the end.

**Work.** 2–3 days.

**Release.** Ships in 0.40.0 (documented under Fixes in [the 0.40.0 notes](release-notes-0.40.0.md)).

## Phase 1: Riff opens again after it updates itself

**State.** Built on 24 November and included in 0.40.0:
- `UpdateInstaller.sessionResult` returns true for Riff's own finished install.
- `UpdateInstallReceiver` then calls `reopenAfterUpdate`, which starts `MainActivity` and posts an "Update installed" notice. `MainActivity` removes the notice as it opens.
- Strings: `update_installed_*`.
- Tests: two in `UpdateInstallerTest`. With them, the update tests pass (28) and Riff+ compiles.
- Recorded under Updates in [the 0.40.0 notes](release-notes-0.40.0.md).

**Left.**
- **Device test:**
  - Install test package version N, then update it from inside the app to N+1, built locally with a raised version code.
  - Check that the success broadcast reaches the new process and that `MainActivity` opens.
  - If the phone blocks the start, check that the notice is shown and opens Riff.
  - Repeat with the screen locked: then only the notice should appear.

**Work.** 1 day.

## Phase 1b: Remove the 1-minute mobile-data loading cap

**Why (owner, 24 November).** Cache reduction Stage 4 narrowed whole-song loading to unmetered Wi-Fi, capping mobile data at 1 minute ahead (`RIFF_AHEAD_SAVER_MS`). The owner wants whole-song loading on mobile data too, restoring the 9 November behaviour where only **Data saver** limits loading to 1 minute ahead.

**Changes.**
1. **Load control (`VolumeBoostProcessor.kt`):**
   - Remove the `metered` gate from `wholeSongAllowed`, `wholeSongMayLoad`, `WholeSongLoadControl`, and `riffWholeSongLoadControl`: whole-song loading runs whenever Data saver is off, on both Wi-Fi and mobile data.
2. **Long-song background fetch (`LongSongFetch.kt`, `PlaybackSources.kt`):**
   - Remove the `metered` gate from `longSongFetchWanted` and `LongSongFetch`, so songs of 14 minutes or more (`LONG_SONG_MS`) also finish loading to disk on mobile data while Data saver is off.
3. **Keep `MeteredNetwork.kt`:** it is still used by mobile/Wi-Fi audio quality (`ProviderStreamResolver`), next-song preload (`Crossfade`), next-song lyrics preload (`RiffApp`), and updates/downloads (`AppContainer`).
4. **Docs:** record the reversal in `docs/cache-reduction-plan-2026-11-13.md` (Stage 4 decision #4) in the same commit.

**Tests.**
- Update `WholeSongLoadingTest` and `LongSongFetchTest` to assert whole-song loading and long-song fetch stay enabled on metered networks when Data saver is off, and stay capped at 1 minute (`RIFF_AHEAD_SAVER_MS`) when Data saver is on.
- Update or retire the metered 1-minute cap assertion in `CacheChecksInstrumentation` / `CacheStage2And4DeviceTest`.
- Focused compile and unit tests on both editions (`compileRiffDebugKotlin`, `compilePlusDebugKotlin`, `WholeSongLoadingTest`, `LongSongFetchTest`, `SeekBackBufferTest`).

**Work.** Half a day.

**Release.** Shared change in `app/src/main` (0 bytes); ships in 0.40.0.

## Phase 2: Quick wins (Riff+, no size)

### 2.1 Night mode (18)

- **Processor:** a compressor in `PlusAudioEffects`, next to `EqualizerProcessor`.
  - Three presets: Light, Medium and Strong.
  - Slow attack and release.
  - Make-up gain capped by the song's known peak (note: `ReplayPeak.kt` is YouTube's most-replayed heatmap, not ReplayGain peak; `PcmNightMode` accepts `songPeakDb` with a 0 dBFS default and enforces a `-0.3 dBFS` peak ceiling so full-scale audio never clips).
- **Setting:** one switch with the preset in Settings → Sound, and one in the player's sound sheet.
- **Cast:** off while casting, as the equalizer is.
- **Tests:** JVM tests of gain reduction on a test tone at each preset, no clipping at full scale, and bypass when off.
- **Work:** 2–4 days.

### 2.2 Vocal clarity (9)

- **Prepared songs:** `SingProcessor` mixes the song and its kept instrumental at a ratio (vocals +3, +6 or +9 dB), on the same frame-for-frame path as Sing. No new model and no new storage.
- **Every other song:** a presence boost on the mid channel (about 1–4 kHz).
- **Tests:** JVM tests on a synthetic song made of a vocal and an instrumental, checking the level rise and that turning it on or off glides without clicks.
- **Work:** 2–3 days.

### 2.3 Sleep queue (19)

- **Calm picks:** quiet, slow, low-energy songs, from what DjAnalysis and the structure reader already keep, weighted towards songs played often. With Phase 5, the mood tags pick instead.
- **Fade at a natural break:** at a phrase end from the structure reader, else at the next gap in the synced lyrics, else at the song's end. Built on `SleepTimerController.kt`.
- **Mostly streamed library:** uses YouTube Music's Sleep and Chill mood lists, read only.
- **Tests:** JVM tests of the pick order and of the fade point on each of the three paths.
- **Work:** 4–6 days.

### 2.4 Ringtone and clip maker (20)

**Correction to the viability report.** Riff already has Set as ringtone (`Ringtone.kt`): Whole song or A part, a preview, and the ringtone set directly with the Modify system settings access. Feature 20 builds on it rather than starting fresh, and the report is corrected in the same commit as this plan.

- **Chorus first:** the part starts on the chorus, from the structure reader's cues or else the most repeated lyric lines, instead of 30 s in.
- **Waveform:** two handles on a waveform replace today's range row, with the existing preview.
- **Fade:** an optional fade in and out, which needs decoding and re-encoding (AAC with the phone's encoder, after M4A export's quality note).
- **Save a clip:** saves the part as a file the user chooses, through M4A export's path, without setting it as the ringtone.
- **Needs Phase 0 first.**
- **Tests:** JVM tests of the chorus pick and the fade envelope, plus the Phase 0 device test extended to a clip.
- **Work:** 4–6 days.

## Phase 3: Appearance (Riff+)

The owner's picks (24 November):
- **Colours:** 16, today's 8 plus Crimson, Orange, Lime, Mint, Sky, Indigo, Magenta and Gold.
- **Special accents:** Match artwork and Custom.
- **Icon styles:** A, C, D (today's) plus E outline, F light tile, H duo and I ink.
- **Tiles:** Split, Horizon, Deep, Pastel, Stripes, Dots, Duotone, Corner and Ring.

The report has the mockup colour values.

1. **Colours.**
   - `AccentPreset` gains the eight colours, each with an app accent readable on Riff's dark surfaces (contrast at least 4.5:1 on the darkest surface, tested) and a partner colour.
   - `generate_icons.py` gains the same colours.
2. **Designs.**
   - The generator draws the 16 designs from Riff's ribbon path, giving 256 foregrounds, adaptive icons, manifest aliases and launch-screen themes.
   - `LauncherIcons.kt` stays generated.
3. **Settings.**
   - Look & feel shows a colour row and one design grid of 16 (styles and tiles together), with the live icon above.
   - **Match artwork** uses the colour the artwork wash already takes, for the app only.
   - **Custom** uses a colour wheel for the app's accent. The icon takes the nearest of the 16 colours, by colour distance in OKLab.
4. **Switching.** `applyLauncher` stays enable-first, disable-after, over 256 aliases. Time it on the phone; if a switch takes over 1 s, batch it off the main thread.
5. **Monochrome (themed) icons:** the 16 designs share three monochrome drawings (ribbons with badge, crossed, duo).
6. **Tests:**
   - The generator's output is checked in by a test: every key has an alias, a foreground, a theme and a manifest entry.
   - Contrast test for the 16 app accents.
   - Nearest-colour test for Custom.
   - **Phone check:** each new design at home-screen size, Stripes and Dots in particular.
7. **Open:** whether styles and tiles share one picker (planned) or stay separate.

**Work.** 6–9 days.

## Phase 4: Timing plain English lyrics (Riff+)

1. **Trial first.**
   - Use 20 of the owner's English songs that have synced lyrics, as the answer key.
   - Run wav2vec 2.0 base (English, CTC, Apache 2.0), exported to ONNX at int8, on Sing's vocals on the PC.
   - The plan goes on only if most lines start within the lyric tolerance the player already uses. Record the result here.
2. **Model:** bundled in `app/src/plus/assets`, about 90 MiB (measured at export). It runs in the ONNX Runtime Riff+ already has.
3. **Alignment:** CTC output, then a Viterbi pass in Kotlin that places the known words, giving line and word times. The result is kept as LRC beside the lyrics cache and marked "Timed on this phone".
4. **When:**
   - Only songs with plain English lyrics and no synced lyrics. A quick check of the text decides.
   - Only after Sing has prepared the song. It runs at background priority, as Sing does.
5. **Tests:** JVM tests of the Viterbi pass on synthetic CTC output; the trial set's scores as a regression test on the PC.
6. **Phone check:** time per song and battery on the test package.

**Work.** 10–15 days.

## Phase 5: "Sounds like this" and mood tags (Riff+)

1. **Owner's choice first:** a small model (about 5 MiB) or none. Planned with the model: PANNs MobileNet (MIT) or YAMNet (Apache 2.0), chosen by a trial on the owner's library.
2. **Embeddings:** one vector per analysed song, made in the idle analysis pass downloads already get (Automix 2.7). About 2 KB each.
3. **Uses:**
   - "Sounds like this" in the song menu, which builds a queue from songs on the phone.
   - Mood and energy tags, for the sleep queue (Phase 2.3) and Automix's DJ order.
4. **Tests:** JVM tests of the nearest-neighbour order and of tags on a fixed set of vectors.

**Work.** 7–10 days.

## Phase 6: 3D sound and running mode (Riff+)

### 6.1 3D sound from stems (10)

- **Placement:** the voice in front and the instrumental widened around it, with a head-related transfer function (SADIE II, Apache 2.0, under 1 MiB). It uses Sing's 2 stems; the stem mixer was dropped, so this is the most it can do.
- **When:** headphones only.
- **Gate:** an owner listen before it ships.
- **Work:** 6–8 days.

### 6.2 Running mode (14)

- **Owner's word first:** it needs the Physical activity permission (`ACTIVITY_RECOGNITION`), asked only when running mode is first turned on.
- **How:** Android's step sensor gives the cadence. Songs with a known tempo within 8 % (or half or double it) are queued and nudged with playback speed, pitch kept.
- **Check first:** Automix's beat timing at speeds other than 1.0.
- **Coverage note:** few streamed songs have a tempo until they are played. The plan records how many in the owner's library do before building.
- **Phone check:** a real run.
- **Work:** 8–10 days.

## Phase 7: The laptop edits the phone's queue

**Why.** The desktop plan's Task 15.10 lets the laptop watch and edit the phone's queue: the touch remote (item 34) the other way round. The messages are already in `:riff-sync` protocol 1 (`QueueSnapshot`, `QueueEdit`, `QueueEditResult`). The phone's handler keeps the defaults today: it refuses a watch and answers an edit with `off`. It overrides only `onQueueEditResult` (`WifiSyncPlayback.kt`).

1. **Phone side, behind a switch that is off until both sides pass:**
   - `onQueueWatch` sends the queue at once, then again after each change, at most every 250 ms.
   - `onQueueEdit` applies Move, Remove, Jump and PlayNext through the player's own queue calls.
   - It answers `gone` for an entry no longer there, and `refused` in a blend's last seconds or on a live stream.
2. **Entry ids:** the queue's own occurrence ids.
3. **Tests:**
   - JVM tests against the desktop's stand-in with the switch off and on.
   - A test where both devices edit at the same moment.
4. **Cross-device check:** with the desktop's Task 15.10.

**Work.** 3–5 days.

## Phase 8: Lane, sizes and release

- Run one full PR lane for both editions.
- Measure the APK sizes against the plan: Riff unchanged (~10.19 MiB); Riff+ ~+5 MiB over 0.30.0 (128.62 MiB with YAMNet, 256 icons and Phases 2–7; Phase 4's ~90 MiB `wav2vec2` model is left out of 0.40.0).
- Write the release notes ([release-notes-0.40.0.md](release-notes-0.40.0.md)), after the release gates in [the 0.20.0 handover](handover-0.20.0.md). Publishing and pushing keep the owner's gate.

## Decisions resolved for 0.40.0 (25–26 November 2026)

1. **Phases 0, 1, 1b, 2, 3, 5, 6 and 7:** all ship in **0.40.0 (code 37)** (Phase 7 stays hidden/inactive alongside Wi-Fi sync until Riff for Windows ships and cross-device checks pass).
2. **Phase 3:** one design picker for all 16 designs (styles and tiles together).
3. **Phase 4 (plain-English lyric timing):** excluded from 0.40.0 after the 25 November trial failed; the engine remains wired behind the unbundled model (`LyricTimingModel.present == false`).
4. **Phase 5:** bundled 4.75 MiB Apache-2.0 YAMNet int8 ONNX model (`assets/audio/yamnet-int8.onnx`).
5. **Phase 6.2:** `ACTIVITY_RECOGNITION` approved for Riff+ only (25 November), requested only when Running mode is first turned on.
6. **Version:** **0.40.0** (version code **37**).

## Implementation log

| Phase | State | Notes |
|---|---|---|
| S | Done (both editions pass `SettingsPagesTest`, `ShellNavigationTest`, `AppearanceTest`) | For 0.40.0, owner 24 November; phone screenshots left for phone check |
| 0 | Done (both editions pass `RingtoneTest`/`M3Batch4Test`; `RingtoneDeviceTest` PASS on API 33 emulator) | Opus remuxed to `audio/ogg` (`.ogg`) with `.mka` fallback; owner set a ringtone on the phone and it works (25 November) |
| 1 | Committed (both editions pass `Update*` tests) | Device self-update check left for the phone |
| 1b | Done (both editions pass `WholeSongLoadingTest`, `LongSongFetchTest`, `SeekBackBufferTest`) | Removed mobile-data 1-minute cap; Data saver remains sole 1-minute cap |
| 2 | Done (both editions compile; Plus passes `NightModeTest`, `VocalClarityTest`, `SleepQueueTest`, `RingtoneClipMakerTest`, `PlusAudioEffectsTest`, `SettingsPagesTest`; Riff passes `RingtoneTest`, `EditionStatsBoundaryTest`, `SettingsPagesTest`) | Night mode (`NightMode.kt`), Vocal clarity (`VocalClarity.kt` + `Sing.kt`), Sleep queue (`SleepQueue.kt`), Ringtone & clip maker (`RingtoneClipMaker.kt`), all Riff+-only via neutral seams |
| 3 | Done (both editions compile; Plus passes `AppearanceTest` and `SettingsPagesTest`) | 16 colours (>= 4.5:1 contrast), Match artwork & Custom (OKLab nearest preset), 16 designs (7 styles + 9 tiles = 256 generated icons/aliases/themes + 3 shared monochrome drawings); owner tried the 16 designs on the phone and they work (25 November) |
| 4 | Engine done, model gated (Plus passes `EnglishLyricAlignerTest`) | `EnglishLyricAligner.kt`: plain-English detector, Kotlin CTC Viterbi forced aligner (line + word timings), Enhanced LRC `"Timed on this phone"` cache, ONNX asset seam (`LyricTimingModel`); ~90 MiB `wav2vec2_en_int8.onnx` held pending owner's 20-song PC trial. **Trial, 25 November: not passed.** 23 English songs of the owner's set with LRCLIB synced lyrics as the key (1,303 lines), Xenova/wav2vec2-base-960h int8 (95.3 MB) on Sing's vocals (`LyricTimingTrial`): 22% of lines start within 0.5 s and 32% within 1 s (the raw mix: 11% and 17%). Removing each song's median shift (the key may be timed to another cut) gives 45% and 55%; 8 songs are then within 0.5 s for 64–88% of lines, and 6 drift by 10 s to 100 s. The aligner's letter table was in the wrong order for this model and is fixed (tested against its `vocab.json`). The phone side is wired (`LyricTiming.kt`, `Edition.timePlainLyrics`, after loading in `LyricsRepository`) and stays off while the model is not bundled. **Owner, 25 November: left out of 0.40.0** |
| 5 | Done with 4.75 MiB YAMNet int8 ONNX (Plus passes `SimilarSongsTest` real ONNX inference & `SleepQueueTest`) | Owner approved ~5 MiB model (25 Nov): bundled Apache-2.0 `assets/audio/yamnet-int8.onnx` (4.75 MiB), wired `YamnetAudioModel` (1024-D embeddings + AudioSet mood/genre tags, acoustic fallback) into `analyseSong`, `AudioTagStore`, `"Sounds like this"`, and `SleepQueue`; notice & `check_release_content.py` updated |
| 6 | Done, ready for phone listen & run checks (Plus passes `SpatialAudioTest`, `RunningModeTest`, `PlusAudioEffectsTest`, `M3Batch3PlusTest`) | 6.1 `SpatialAudio.kt`: headphones-only 3D sound toggle added to Settings → Sound and Now Playing → Playback tools (off by default, for owner listen check). 6.2 `RunningMode.kt`: owner approved `ACTIVITY_RECOGNITION` (25 Nov); added to Plus manifest only, wired `RunningModeController` (`TYPE_STEP_DETECTOR`) + `RunningModeTile` in Settings → Playback asking permission only on first turn-on. Owner, 25 November: 3D sound listened to and works; running mode cannot be run-tested now and ships in 0.40.0 without the real-run check |
| 7 | Done (both editions & `:riff-sync` pass `WifiSyncReverseRemoteTest` and `WifiSyncRemoteTest`) | `PhoneQueueServer.kt` wired into `PhoneSyncHandler`/`WifiSyncLink` behind default-off `reverseTouchRemoteEnabled` switch (250 ms debounce, occurrence ids, GONE/REFUSED); cross-device check with desktop Task 15.10 pending |
| 8 | Done (`verify.py --lane pr --offline` → `PASS_LOCAL`, all 9 gates PASS on both editions) | Release APKs measured: Riff **10.17 MiB** (10,669,160 bytes; 0 bytes Plus bloat), Riff+ **123.83 MiB** (129,844,703 bytes; +0.41 MiB for Phases 2–7 including 256 icons, prior to gated Phase 4/5 models); release notes, version number, signing, pushing and publishing keep owner gates. **Final lane, 25 November (589e17a6, 0.40.0 code 37):** `verify.py --lane pr --offline` → `PASS_LOCAL`, all 9 gates PASS on both editions (the run before failed only `WhatsNewTest`, whose cards were still 0.30.0's; fixed in 589e17a6). Unsigned release APKs: Riff **10.19 MiB** (10,685,548 bytes), Riff+ **128.62 MiB** (134,862,906 bytes); lyric timing left out, so no wav2vec2 model |
