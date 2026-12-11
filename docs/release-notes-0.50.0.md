# Riff 0.50.0 (version code 39) — draft, not published

**Android 11 or later**, 64-bit ARM phones. Riff and Riff+ use the same certificate as 0.20.0 to 0.45.0 (SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`) and update 0.45.0 in place: downloads, the queue, history, pins, settings and placed widgets are kept. Riff for Windows is not part of this version.

## Pages and type

- **Type and text size:** text across the app uses **SF Pro Display**, slightly smaller (0.88× scale), including the Riff+ stats line above the player, paired with cleaner, trimmed copy across empty states and settings.
- **Home** keeps a **Home** title at the top above the greeting and the moods button. It uses the dark glow background (cover colour on Home was dropped), with secondary grey subtitles under songs and tiles, and play counts where available. Picking a mood still colours the page while that mood is open. Moods have a sheet of their own with covers. Speed dial is as it was.
- **Library** is a field of covers you can drag in every direction, or a list, on the dark glow background. History, Downloads, On this phone and Encore are always in view.
- **Search** uses the dark glow background, with a smaller search bar and category pills at the bottom under the thumb. While **All** is shown, tapping a category pill scrolls straight to that row. The best match is a large cover that grows; tapping a top result's name opens the song, album or artist, and tapping an artist name anywhere in Search opens the artist page. Song rows and recent artist cards are smaller, and recent finds keep their pictures.
- **Artist pages** show the top songs with smooth gradient colour bars, then the records as a shelf: the one in front opens with its songs, and the large artist name crossfades into the top bar as you scroll. Videos on an artist's page open in the Watch player, with **Play as a song** in the menu. **See all** is a field of covers or a wall of posters.
- **Album and playlist pages** show each song's length and its YouTube play count.
- **Radio** is a building: every station on air is a lit window. Each station has its own room with a glass **Listen / Watch** pill you can drag or tap, output and volume controls on the player, a slower background drift while listening, and your saved stations on the top floor. Listening no longer loads the picture at full size: about 60 MB an hour signed in and about 250 MB signed out, when it could be almost 3 GB before.
- **Podcasts** have their own page and player: the episode's pictures are its seek bar, with chapters, 15 and 30 second steps, speed, output and volume controls, and the glass **Listen / Watch** pill. Opening an episode carries its cover and title smoothly from the mini player. Riff remembers where you stopped in each episode.

## Full-screen video player and 1080p video

- **Shared full-screen player** for Podcasts and Radio, sideways and edge to edge:
  - Tap to show controls (auto-hides after 3 s while playing); double-tap the left or right third for −15 s or +30 s totals.
  - Drag along the pink timeline to scrub with chapter film frames and haptic ticks; pinch to fill or fit; drag down to leave.
  - Lock bar at the bottom with a hold-to-unlock gesture.
  - Output and volume controls sit on the player and in the top bar (moved out of the menu).
  - For live stations: a deep-pink **LIVE** badge, and a **Go live** button with the lag time whenever playback falls more than 30 s behind the normal live edge.
- **1080p video:** video streams default to **1080p** (Auto/1080p on both Wi-Fi and mobile data; the 480p mobile limit was removed). Pick quality, speed, captions, sleep timer or sound only from the player's Settings sheet; changing quality flushes the old buffer right away.

## Player look, Animated covers and Living backdrop

- **Animated covers** (**Settings → Look & feel**, **on by default**; **Animated covers on Wi-Fi only** **off by default**): looks up official looping album covers from Apple Music and TIDAL without cookies, plays them silently without taking audio focus, dissolves them into the backdrop, keeps them in a 150 MB disk cache, and clears that cache each day at 04:00 local time.
- **Living player background** (**Settings → Look & feel**, **on by default**, zero network): gently moves the cover's four colours behind the player while music plays, easing between covers without a flash. In Riff+, a post-EQ bass pulse moves the colours with the beat (no microphone access).

## Your listening

- **Encore** has a new page. Everything you played lies in a heap of covers, each as large as the time you spent with it: pick them up, throw them, tilt the phone. Below are your days, a clock you turn, facts, top lists, a calendar of covers and coins to collect.
- **Toybox** (Wrapped), the story of your year, is on Home and Encore from 1 December to 31 January: small scenes to watch, push and share, made of what you played. For 2026 it tells your time since October, when Riff began to count.
  - Holds one song across 3–4 scenes and smoothly crossfades over 2 seconds on song changes, pre-buffering the next track a scene ahead, cueing at the loudest segment from Automix analysis (or 33% in), fading out over 0.4 s on hold, Share and close, and falling back to Toybox's own sound when offline — without counting as a play.
  - Stacks the top controls, 3D lead-in line and auto-sizing 3D title in one column so nothing overlaps on small screens, moves numbers into clean scene-tinted tickets, and displays large covers with title and artist on every song scene (and the most-played track on aggregate scenes).
  - Waits for your real year data instead of showing sample numbers, waits for fonts and covers before Share captures a card, steps back or forward on a short tap across all 212 scenes, and pauses timers and sound when you hold on empty space.

## Wi-Fi sync, the sideways player and Riff

- **Wi-Fi sync** is simpler to read: each PC is one card showing your phone, the link and the PC, with one main button (Sync now, Retry, Continue on the PC or Open remote) and a **⋯** sheet for copying settings, the connection check, diagnostics and Forget. Pairing is one sheet with three ways: **Nearby**, **Scan QR** and **Address**. A PC's own switch shows only when you have two or more PCs, or when it is off.
- **Choosing where music plays** takes one tap: the player's output list moves playback to the phone or the PC directly (the slide-to-move bar is gone), and **Bluetooth and wired devices** opens the phone's own list.
- **The player turned sideways** looks like Riff for Windows: the cover fills the left half edge to edge and fades into the controls on the right (animated covers too), and every control fits without scrolling.
- **In Riff as well as Riff+:** **Most replayed** on the seek bar, and **pairing with a PC by scanning its QR code** (Riff asks for the camera only when you tap Scan QR). Riff is about 0.4 MB larger for it.

## Queue, widgets and output icons

- **The queue** shows the next songs largest, each with the time it starts, and matches the main player's shuffle and repeat icons. Hold a song or its handle to move it, swipe to remove it, with Undo.
- **Eight widgets** in the colour of the song: Small, Bar, Cover, Player, Up next, Ring, Speed dial and Encore. Widgets you placed earlier stay where they are and get the new look. Their buttons work while Riff is closed.
- New two-tone icons in the player for headphones, earphones, laptops, TVs and other outputs, with their names.
- The update notice is a small window on Home, with **Later** and **Skip this version**.

## Fixes

- On some phones with Android 11, pausing or selecting songs could close Riff: their vibration motor said it could do something that it cannot. This was in 0.45.0 as well.
- Songs that a label had also put into a podcast are songs again: they count in Encore, and their playlists play as music. Music videos keep their video track and non-music handling.
- **See all** on an artist's page no longer closes Riff when YouTube lists a record twice. The On device page had the same fault.
- **Android 12:** glass no longer keeps showing the page you were on before.
- The notification shows the next song's cover with its title, sharper and without black bars, and a download's cover offline.
- Riff no longer closes when it is opened after a widget started it.
- Live stations start at the live moment (they could start hours behind), and no longer fail at random with "could not be reached" on YouTube's second (`tcl`) player build (also in 0.45.0).
- Podcast video loads faster with tap pre-resolve and a single-pass loader; Radio opens with about a fifth of the data.
- Fixed full-screen player controls failing to reappear on tap or failing to hide when locked, a tight **All** filter touch target in signed-out Library, an extra host state read during mini-player drag, a mid-measure list shift on the Radio building, and a track-change dark flash on the Living player background.
- Phones older than Android 13 showed a speaker as the icon for themselves.

## Known limits

- Verified on Android 12 (API 31: Riff 80/80, Riff+ 80/80) and Android 16 (API 36: Riff 81/81; Riff+ 81/81 over two runs, see Candidate) emulators, plus full Riff (2,392) and Riff+ (2,581) unit suites and the PR lane (`PASS_LOCAL` on both editions). Living Background, SF Pro player stats, and Wrapped were also verified on the owner's physical phone; the 10 December Wi-Fi sync restyle, sideways player, Most replayed and QR pairing in Riff were checked by tests and emulators only.
- On the Android 11 (API 30) emulator, `SeekTimingDeviceTest#aDownloadedSongPlaysAgainAtOnceAfterEverySeek` failed in both editions and 3/3 standalone repeat runs on Riff (medians 502–541 ms vs 500 ms limit; `moving` always under 1,000 ms); `0.45.0` shows the same API 30 emulator timing result.
- The Android 11 (API 30) emulator image is no longer on the build laptop, so rc3's lanes ran on API 31 and 36 only. Release (arm64-v8a) Riff+ still hits an x86_64 `libndk_translation` segfault on the API 31 emulator when launched, as 0.45.0 Riff+ does; it installs in place there, and the x86_64 debug Riff+ passes the API 31 lane (ARM64 phones are unaffected).
- Signed-in pages, landscape phone checks of the new full-screen player and review fixes, notification cover delay on that Android 12 phone, and approval of the 9 updated screenshots (`output/baselines-0.50.0/`) still need the owner's look.
- The limits listed for [0.45.0](release-notes-0.45.0.md) still apply, except where this page changes them.

## Candidate

**0.50.0-rc3**, built on 11 December 2026 from commit `faea004b` (local branch `phone-0.50.0-rc3`, not pushed), in a clean worktree checkout (`sourceState = clean`, removed after verification; APK output kept in `artifacts/release/0.50.0-rc3/`). It replaces rc2 (`7b083ba4`, 6 December) and adds the 10 December work: the Wi-Fi sync restyle, the sideways player, Most replayed and QR pairing in Riff, and the PR lane fixes for them.

- PR lane (`verify.py --lane pr` on `faea004b`): **PASS_LOCAL** on all 9 gates across both editions (`pr-20261210T204138Z`: Riff `2,392` tests, Riff+ `2,581` tests, 0 lint errors). The first lane (`pr-20261210T185436Z`) failed and was fixed in `faea004b`: two files over the static-check limits, a lint indentation error, sideways-player touch targets under 48 dp at large text (the controls now scroll when text is enlarged), a test still looking for the QR guard in its Riff+ file, and the release-content check not yet expecting the camera permission in Riff.
- Emulator lanes (`faea004b`, headless, network off):
  - Riff on Android 12 (API 31): `80/80` **PASS_LOCAL** (`emulator-20261210T221114Z`).
  - Riff+ on Android 12 (API 31): `80/80` **PASS_LOCAL** (`emulator-20261210T234212Z`). Its first run (`emulator-20261210T223722Z`) failed 4 timing tests (three crossfades ran at about half real time, one screen capture timed out) on an emulator started straight after another; rerun alone after a settle, it passed.
  - Riff on Android 16 (API 36): `81/81` **PASS_LOCAL** (`emulator-20261211T000055Z`). Its first run crashed at test 2 waiting 15 s for the media controller, right after boot.
  - Riff+ on Android 16 (API 36): **not a clean single run.** Run 1 (`emulator-20261210T231527Z`) failed only `DownloadTimeLimitDeviceTest` (Android's time limit never came); run 2 (`emulator-20261211T001608Z`) failed only `OwnerFeaturesDeviceTest#theBackupWritesReadsAndRemovesItsFilesInDocuments` (`Failed(files=1)`). Every test passed in at least one of the two runs, and the backup test then passed 4/4 alone on the same emulator and build (both files written, `failed=0`). Treated as emulator flakes, not fixed.
- Clean worktree candidate build (`faea004b`, `build-release-candidate.ps1 -Offline`): Riff unit suite (`2,392` tests) & release lint **PASS**, Riff+ unit suite (`2,581` tests) & release lint **PASS**, release content check (Riff and Riff+ both ask for the camera, never requiring one; only Riff+ asks for physical activity) & license audit (`267` deps) **PASS**, `apksigner` pinned certificate (`e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`) verified, `aapt2` confirms `com.musicglass.personal`, `0.50.0` (39), minSdk 30.
- In-place `0.45.0 -> 0.50.0-rc3` upgrade on API 31 emulator (`riff-glass-31`), from a device with no earlier record of the package: `riff-0.45.0.apk -> riff-0.50.0.apk -> riff-plus-0.50.0.apk` installed in place keeping `firstInstallTime`, version upgraded `38 -> 39` (`0.45.0 -> 0.50.0`), on-device `base.apk` SHA-256 digests matched `SHA256SUMS.txt`, and Riff cold-launched with no crash (`2,121 ms` on the translated x86_64 emulator; 0.45.0 took `3,206 ms` on the same run).
- Toybox checks were not rerun for rc3: nothing under Toybox changed after rc2.

| File | Package, version | Size | SHA-256 |
|---|---|---:|---|
| `riff-0.50.0.apk` (Riff) | `com.musicglass.personal`, 0.50.0 (39) | 12.6 MiB (`13,254,882 B`) | `dad9f7a63ad805b6d5c8d4f9885c337bd869eac892ee3173a665e30f33a81fb0` |
| `riff-plus-0.50.0.apk` (Riff+) | `com.musicglass.personal`, 0.50.0 (39) | 130.6 MiB (`136,996,595 B`) | `347e1d625e2fbf07004dec370a1d524000c8ddf871074b73fd47fd3eeb1a1623` |

## Verifying a package

Check the files against `artifacts/release/0.50.0-rc3/SHA256SUMS.txt`, and check each APK's signature with `apksigner verify --print-certs` against the pinned SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`.
