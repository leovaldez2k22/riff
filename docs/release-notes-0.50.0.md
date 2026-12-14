# Riff 0.50.0 (version code 39) — draft, not published

**Android 11 or later** (64-bit ARM phones) and **Windows 10 (22H2) or Windows 11** (x64). Riff and Riff+ use the same certificate as 0.20.0 to 0.45.0 (SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`) and update 0.45.0 in place: downloads, the queue, history, pins, settings and placed widgets are kept. **Riff for Windows 0.50.0** (`Riff-0.50.0.msi`, unsigned) updates 0.45.0 in place and preserves existing data in `%LOCALAPPDATA%\Riff\stable\`.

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

## Riff for Windows 0.50.0

- **Phone 0.50.0 parity (excluding Wrapped/Toybox):** **SF Pro Display** typography at 0.88× scale, two-tone output icons backed by WASAPI `PKEY_AudioEndpoint_FormFactor`, **Living player background** (SkSL shader + post-EQ bass pulse), cookie-free **Animated covers** (Apple Music / TIDAL) decoded via Windows Media Foundation (`IMFSourceReader` in `riff_windows.dll`), redesigned Queue, Artist page, **See all** (Drift & Posters), Album/Playlist play counts & track length, Home (Dark glow, cover-tile Moods, B&W `Archive mix` in Forgotten favourites), Search (rich recent finds & pill index), Library (Drift field + 50k-row Table), Radio Building & Radio Room (live-edge playback + **Go live**), Podcasts Film Stage & Episode Player (storyboard seek + `episode_progress`), Theater full-screen video player, Encore 14-body physics Heap & 24-hour Clock, and refreshed Mini Player & Tray.
- **Full Player & navigation smoothness:** eliminated Direct3D12 PSO open/close stutter by unifying Media Foundation video frames to `RGBA_8888`, marking turntable/fallback rasters immutable with off-thread pre-rasterization, moving hero-cover rounded corners into the zero-FBO edge-fade SkSL shader, keeping `RiffFullPlayer` composed off-window with a unified offscreen `ControlsColumn` FBO, and deferring secondary page shader primers until idle. Fixed Windows 11 false-positive `SPI_GETSCREENREADER` screen-reader bridge overhead and page-flash regressions on Home.
- **Icon sync, backdrop & packaging:** app icon style changes now update the Windows taskbar and shortcuts cleanly (`WindowsIconSync`), covers without pre-computed palette data derive their dominant colour and 36-cell backdrop mesh from decoded pixels, and the ProGuard-shrunk `Riff-0.50.0.msi` ships audio-only FFmpeg 8.1 DLLs, pre-extracted `jnidispatch.dll` and `sqlitejdbc.dll`, AppCDS (`riff-app.jsa`), and audio worker protocol `riff-audio/2.27` (`170.83 MiB` MSI).

## Known limits

- Verified on Android 12 (API 31, Riff 80/80) and Android 16 (API 36, Riff 81/81 and Riff+ 81/81) emulators, plus full Riff (2,384) and Riff+ (2,578) unit suites and the PR lane (`PASS_LOCAL` on both editions). Living Background, SF Pro player stats, and Wrapped were also verified on the owner's physical phone.
- On the Android 11 (API 30) emulator, `SeekTimingDeviceTest#aDownloadedSongPlaysAgainAtOnceAfterEverySeek` failed in both editions and 3/3 standalone repeat runs on Riff (medians 502–541 ms vs 500 ms limit; `moving` always under 1,000 ms); `0.45.0` shows the same API 30 emulator timing result.
- The Riff+ instrumentation lane was not run on API 31 (arm64-v8a release APKs of both `0.45.0` and `0.50.0` Riff+ also hit an x86_64 `libndk_translation` segfault on that emulator; ARM64 phones are unaffected, and x86_64 debug Riff+ passes on API 36).
- Signed-in pages, landscape phone checks of the new full-screen player and review fixes, notification cover delay on that Android 12 phone, and approval of the 9 updated screenshots (`output/baselines-0.50.0/`) still need the owner's look.
- The limits listed for [0.45.0](release-notes-0.45.0.md) still apply, except where this page changes them.

## Candidate

Built on 6 December 2026 from commit `7b083ba4` (branch `phone-0.50.0-rc2`), in a clean worktree checkout (`sourceState = clean`, removed after verification; APK output kept in `artifacts/release/0.50.0-rc2/`). Checks run across `55e38ff7` / `687cb468` / `7b083ba4`:

- PR lane (`verify.py --lane pr` on `55e38ff7`): **PASS_LOCAL** on all 9 gates across both editions (`pr-20261206T123506Z`: Riff `2,384` tests, Riff+ `2,578` tests, 0 lint errors).
- Toybox checks: `test_toybox.mjs` **PASS** (212 scenes, Share gate, hold-pause); `check_scenes.py` **PASS** (188 scenes, all 4 sizes, 0 BAD).
- Emulator lanes (`687cb468`, headless): Riff on Android 12 (API 31, `80/80`, `emulator-20261206T141325Z`) **PASS_LOCAL**; Riff on Android 16 (API 36, `81/81`, `emulator-20261206T143104Z`) **PASS_LOCAL**; Riff+ on Android 16 (API 36, `81/81`, `emulator-20261206T144340Z`) **PASS_LOCAL**.
- Clean worktree candidate build (`7b083ba4`, `build-release-candidate.ps1`): Riff unit suite (`2,384` tests) & release lint (`0` errors) **PASS**, Riff+ unit suite (`2,578` tests) & release lint (`0` errors) **PASS**, release content check & license audit (`257` / `267` deps) **PASS**, `apksigner` pinned certificate (`e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`) verified, `aapt2` confirms `com.musicglass.personal`, `0.50.0` (39).
- In-place `0.45.0 -> 0.50.0-rc2` upgrade on API 31 emulator (`riff-glass-31`): `riff-0.45.0.apk -> riff-0.50.0.apk -> riff-plus-0.50.0.apk` installed in place keeping `firstInstallTime`, version upgraded `38 -> 39` (`0.45.0 -> 0.50.0`), on-device `base.apk` SHA-256 digests matched `SHA256SUMS.txt`, and Riff cold-launched cleanly (`868 ms`).

| File | Package, version | Size | SHA-256 |
|---|---|---:|---|
| `riff-0.50.0.apk` (Riff) | `com.musicglass.personal`, 0.50.0 (39) | 12.2 MiB (`12,780,415 B`) | `b5056a9012c75f9e2103594dd6685c3238a16478303d16a62a308df29abb9596` |
| `riff-plus-0.50.0.apk` (Riff+) | `com.musicglass.personal`, 0.50.0 (39) | 130.6 MiB (`136,963,575 B`) | `6be8e380df51d9073a6c0976fe65005d452a1b231c09b5a81ff7e64507563e81` |
| `Riff-0.50.0.msi` (Windows x64, unsigned) | `Riff`, 0.50.0 (`340df78d`, `riff-audio/2.27`) | 170.83 MiB (`179,130,592 B`) | `5c17fb2eacab8ba63ba89486c9e2e86af54a710f79c815bf6591587b156822ec` |

### Windows 0.50.0 verification (`desktop_first_play_handoff`, `340df78d`)

- Desktop lane (`verify.py --lane desktop --offline`, `desktop-20261214T114724Z`): **PASS_LOCAL** (`compile: PASS`, `unit: PASS` across all `2,330` tests including `DesignLintTest`, `MotionLintTest`, `MsiPolishRoundTest`, `:desktop-data:test`, and `:riff-sync:test`, `provider-jvm: PASS`).
- PR lane (`verify.py --lane pr`, `pr-20261214T120418Z`): **PASS_LOCAL** on all 9 gates across both Android editions (`script-tests`, `static` with 0 findings across 431 files, `build`, `artifactIdentity`, `jvm`, `lint`, `release-content`, `apk`, `solver-seam`).
- Package & PE audits on the ProGuard release image: `scripts/desktop/audit-package.py` **PASS** (`riff-audio/2.27`, `desktop.jar` SHA-256 `f8bd1251eebe12c0c92ae75d8fecab3c4eb3fa1949d183d3371cb48af815fa36`, test harness excluded, licenses/provenance matched); `scripts/desktop/audit-phase1-package.py` **PASS** (10 native libraries, x64 PE32+ Windows 10/11 system imports only).
- Interactive `RIFF_STARTUP_SAMPLER=1` verification on Windows 11 (Intel Iris Xe D3D12): Full Player open flight `20–49 ms` (0 slow frames), close `max=38 ms` (0 slow frames), reopen `max=30 ms` (frame `#0 = 12 ms`).
- Installed ProGuard MSI smoke test on Windows 11 (`Riff-0.50.0.msi`, 14 December 2026): **PASS** — owner verified clean install, warm AppCDS restart, smooth Full Player open/close, playback, tab navigation, and preserved user data in `%LOCALAPPDATA%\Riff\stable\`.
- Known Windows limits: installer is unsigned (Windows SmartScreen prompt expected) and in-app auto-updater stays off; 8-hour audio soak was not repeated for this UI/packaging polish pass.

## Verifying a package

Check the files against `artifacts/release/0.50.0-rc2/SHA256SUMS.txt`, and check each APK's signature with `apksigner verify --print-certs` against the pinned SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`.
