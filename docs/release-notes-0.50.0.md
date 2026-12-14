# Riff 0.50.0 (version code 39) — published 14 December 2026

**Android 11 or later** (64-bit ARM phones) and **Windows 10 (22H2) or Windows 11** (x64). Riff and Riff+ use the same certificate as 0.20.0 to 0.45.0 (SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`) and update 0.45.0 in place: downloads, the queue, history, pins, settings and placed widgets are kept. **Riff for Windows 0.50.0** (`Riff-0.50.0.msi`, unsigned) updates 0.45.0 in place and preserves existing data in `%LOCALAPPDATA%\Riff\stable\`.

## Pages and type

- **Type and text size:** text across the app uses **SF Pro Display**, slightly smaller (0.88× scale), including the Riff+ stats line above the player, paired with cleaner, trimmed copy across empty states and settings.
- **Home** keeps a **Home** title at the top above the greeting and the moods button. It uses the dark glow background (cover colour on Home was dropped), with secondary grey subtitles under songs and tiles, and play counts where available. Picking a mood still colours the page while that mood is open. Moods have a sheet of their own with covers. Speed dial is as it was.
- **Library** is a field of covers you can drag in every direction, or a list, on the dark glow background. History, Downloads, On this phone and Encore are always in view.
- **Search** uses the dark glow background, with a smaller search bar and category pills at the bottom under the thumb. While **All** is shown, tapping a category pill scrolls straight to that row. The best match is a large cover that grows; tapping a top result's name opens the song, album or artist, and tapping an artist name anywhere in Search opens the artist page. Song rows and recent artist cards are smaller, and recent finds keep their pictures.
- **Artist pages** show the top songs with smooth gradient colour bars, then the records as a shelf: the one in front opens with its songs, and the large artist name crossfades into the top bar as you scroll. Videos on an artist's page open in the Watch player, with **Play as a song** in the menu. **See all** is a field of covers or a wall of posters. When you turn a record over, its songs sit on a smooth wash of the cover's colours (it showed blocky pixels before rc4).
- **Album and playlist pages** show each song's length and its YouTube play count.
- **Radio** is a building: every station on air is a lit window. Each station has its own room with a glass **Listen / Watch** pill you can drag or tap, output and volume controls on the player, a slower background drift while listening, and your saved stations on the top floor. Listening no longer loads the picture at full size: about 60 MB an hour signed in and about 250 MB signed out, when it could be almost 3 GB before.
- **Podcasts** have their own page and player: the episode's pictures are its seek bar, with chapters, 15 and 30 second steps, speed, output and volume controls, and the glass **Listen / Watch** pill. Opening an episode carries its cover and title smoothly from the mini player. Riff remembers where you stopped in each episode.

## Full-screen video player and 1080p video

- **Shared full-screen player** for Podcasts and Radio, sideways and edge to edge:
  - Tap to show controls (auto-hides after 3 s while playing); double-tap the left or right third for −15 s or +30 s totals.
  - Drag along the pink timeline to scrub with chapter film frames and haptic ticks; drag down to leave.
  - **Pinch to zoom** (rc4, owner 12 December): spread two fingers to enlarge the picture, never smaller than its normal size and up to 3× (further only when a tall picture needs it to cover the screen). When the picture reaches **full screen** you feel two short, strong thuds, and it **locks there** while your fingers are still down until you spread them about 2 cm further; a pinch let go just short of full screen settles on it. One finger moves a zoomed picture, and a small pill shows the zoom: tap it to fit the picture again.
  - Lock bar at the bottom with a hold-to-unlock gesture.
  - Output and volume controls sit on the player and in the top bar (moved out of the menu).
  - For live stations: a deep-pink **LIVE** badge, and a **Go live** button with the lag time whenever playback falls more than 30 s behind the normal live edge.
- **1080p video:** video streams default to **1080p** (Auto/1080p on both Wi-Fi and mobile data; the 480p mobile limit was removed). Pick quality, speed, captions, sleep timer or sound only from the player's Settings sheet; changing quality flushes the old buffer right away.

## Player look, Animated covers and Living backdrop

- **Animated covers** (**Settings → Look & feel**, **on by default**; **Animated covers on Wi-Fi only** **off by default**): looks up official looping album covers from Apple Music and TIDAL without cookies, plays them silently without taking audio focus, dissolves them into the backdrop, keeps them in a 150 MB disk cache, and clears that cache each day at 04:00 local time.
- **Living player background** (**Settings → Look & feel**, **on by default**, zero network): gently moves the cover's four colours behind the player while music plays, easing between covers without a flash. In Riff+, a post-EQ bass pulse moves the colours with the beat (no microphone access).
- **Album pages** play the album's animated cover at the top when it has one, take their colour from it, and centre the album's title and details. The player's backdrop uses the same animated cover.
- An artist's videos open on a page of their own.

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
- New two-tone icons in the player for headphones, earphones, laptops, TVs and other outputs, with their names, plus matching two-tone bottom navigation icons (**Home**, **Podcasts**, **Radio**, **Library**, **Search**) in the floating bar and side rail.
- In Now Playing, pausing smoothly zooms the full-bleed cover art, animated cover or song video optically out (`1.05×` → `1.00×`, borderless) and restores it when playback resumes.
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
- In the **Listen / Watch** player, the channel name under a music video (for example "AdelaMusicVEVO") opens the artist's page; it did nothing before.
- Live stations on YouTube Music's Home are shown as wide cards and placed from the 6th to the 10th shelf, a new place with each fresh Home, when YouTube sends a shelf of them. Live performance shelves (recorded concerts) stay where YouTube puts them and play as songs.
- Fixed full-screen player controls failing to reappear on tap or failing to hide when locked, a tight **All** filter touch target in signed-out Library, an extra host state read during mini-player drag, a mid-measure list shift on the Radio building, and a track-change dark flash on the Living player background.
- Phones older than Android 13 showed a speaker as the icon for themselves.
- In the queue, a tap on the bottom bar no longer plays the song behind it, and the songs beside and below the bar can still be tapped. The full-screen player, output picker and pop-up menus have small fixes too.
- Lighter on the phone: Riff gives back cached pages and pictures when Android runs short of memory, the new Home, queue, player background and animated covers start faster from first install, and the Search "see all" grid, the Living background and animated covers do less work per frame. Nothing looks or sounds different.
- Missing YouTube Music artworks and generated mix covers (Replay Mix, Archive Mix, My Supermix, Discover Mix): artwork URL validation now accepts `gstatic.com` and `music.youtube.com`, normalizes protocol-relative `//...` thumbnail URLs to HTTPS, and collection headers fall back across `thumbnail`, `foregroundThumbnail` and `thumbnailRenderer`.

## Riff for Windows 0.50.0

- **Phone 0.50.0 parity (excluding Wrapped/Toybox):** **SF Pro Display** typography at 0.88× scale, two-tone output icons backed by WASAPI `PKEY_AudioEndpoint_FormFactor`, **Living player background** (SkSL shader + post-EQ bass pulse), cookie-free **Animated covers** (Apple Music / TIDAL) decoded via Windows Media Foundation (`IMFSourceReader` in `riff_windows.dll`), redesigned Queue, Artist page, **See all** (Drift & Posters), Album/Playlist play counts & track length, Home (Dark glow, cover-tile Moods, B&W `Archive mix` in Forgotten favourites), Search (rich recent finds & pill index), Library (Drift field + 50k-row Table), Radio Building & Radio Room (live-edge playback + **Go live**), Podcasts Film Stage & Episode Player (storyboard seek + `episode_progress`), Theater full-screen video player, Encore 14-body physics Heap & 24-hour Clock, and refreshed Mini Player & Tray.
- **Full Player & navigation smoothness:** eliminated Direct3D12 PSO open/close stutter by unifying Media Foundation video frames to `RGBA_8888`, marking turntable/fallback rasters immutable with off-thread pre-rasterization, moving hero-cover rounded corners into the zero-FBO edge-fade SkSL shader, keeping `RiffFullPlayer` composed off-window with a unified offscreen `ControlsColumn` FBO, and deferring secondary page shader primers until idle. Fixed Windows 11 false-positive `SPI_GETSCREENREADER` screen-reader bridge overhead and page-flash regressions on Home.
- **Icon sync, backdrop & packaging:** app icon style changes now update the Windows taskbar and shortcuts cleanly (`WindowsIconSync`), covers without pre-computed palette data derive their dominant colour and 36-cell backdrop mesh from decoded pixels, and the ProGuard-shrunk `Riff-0.50.0.msi` ships audio-only FFmpeg 8.1 DLLs, pre-extracted `jnidispatch.dll` and `sqlitejdbc.dll`, AppCDS (`riff-app.jsa`), and audio worker protocol `riff-audio/2.27` (`170.83 MiB` MSI).

## Known limits

- Verified on Android 16 (API 36: Riff 81/81, Riff+ 81/81) emulators and on Android 12 (API 31), where every test passed except crossfade timing tests (blends run at about half real time on that emulator), one mini-player capture and the Documents backup test, each passing in a rerun or alone (see Candidate); plus full Riff (2,399) and Riff+ (2,588) unit suites. Living Background, SF Pro player stats, and Wrapped were also verified on the owner's physical phone; the 10 December Wi-Fi sync restyle, sideways player, Most replayed, QR pairing in Riff and Gemini's 9 December fixes were checked by tests and emulators only.
- On the Android 11 (API 30) emulator, `SeekTimingDeviceTest#aDownloadedSongPlaysAgainAtOnceAfterEverySeek` failed in both editions and 3/3 standalone repeat runs on Riff (medians 502–541 ms vs 500 ms limit; `moving` always under 1,000 ms); `0.45.0` shows the same API 30 emulator timing result.
- The Android 11 (API 30) emulator image is no longer on the build laptop, so rc3's lanes ran on API 31 and 36 only. Release (arm64-v8a) Riff+ still hits an x86_64 `libndk_translation` segfault on the API 31 emulator when launched, as 0.45.0 Riff+ does; it installs in place there, and the x86_64 debug Riff+ passes the API 31 lane (ARM64 phones are unaffected).
- Signed-in pages, landscape phone checks of the new full-screen player and review fixes, notification cover delay on that Android 12 phone, and approval of the 9 updated screenshots (`output/baselines-0.50.0/`) still need the owner's look.
- The limits listed for [0.45.0](release-notes-0.45.0.md) still apply, except where this page changes them.

## Candidate

**0.50.0-rc5** (rebuilt 14 December 2026 from commit `1078d12a`, branch `redesign_control_panel_icons`, not pushed; APK output in `artifacts/release/0.50.0-rc5/`). Builds on rc4 (`1e3ba696`) with:
- **Continuous Home & mood/category pagination** (`1078d12a`): preserves YouTube Music's `continuation` token after the initial load for Home (`FEmusic_home`) and mood/category feeds (`homeHasMore`, `loadMoreHomeSections`, `invalidateHome`), automatically appending subsequent category shelves as you scroll near the bottom (`HomePage.kt`) with a Retry action if a continuation request fails.
- **Scroll-driven bottom bar & mini-player morph** (`29c8b5fb`, verified on owner's physical phone): scrolling down past a small threshold smoothly shrinks the left navigation pill into a circular active-destination button while translating and narrowing the mini-player to dock inline between it and the right Search circle (hiding the secondary skip button and ellipsizing title/artist cleanly); scrolling up or tapping the collapsed left nav circle restores the full two-row layout. Configurable via **Settings → Look and feel → Collapse bar on scroll** (enabled by default).
- **Streamlined Settings copy** (`29c8b5fb`): removed explanatory helper blurbs under Settings toggles and sub-pages, Settings main-page section tile summaries, preview badges, and the redundant main-page build footer (keeping build info in **Settings → About** and active status/warning messages intact).
- **Immediate-background glass panels** (`5a140b04`, verified on owner's physical phone): `GlassNotice` refracts an overlay backdrop covering the active player, lyrics, queue, or shell (preserving video `SurfaceView` hole-punch); `FrostedAlertDialog`, `GlassSheet`, and `PlayerActionMenu` record their own frosted surfaces into local `RiffBackdrop`s so nested glass tiles and segmented controls never leak Home; and full-screen player/lyrics/queue/account surfaces scope `LocalRiffBackdrop` and `LocalPageBackdrop` locally.
- **Wi-Fi sync updates ported from desktop** (`5a140b04`, verified on phone): instant Speed Dial pin push (`WifiSyncLink.kt`), clamped volume with immediate force-echo back to PC (`setLocalVolume`), and the PC volume slider on `WifiSyncRemoteScreen`.
- **Playback RAM, GPU, and idle-overhead optimizations** (`2a725a86`, guided by live ADB profiling on the owner's phone):
  - `LivingBackdrop` tuned to 20 fps (`49 ms` step, `45 ms` sleep — 1 wake/step on 60/90/120 Hz) and clipped below the opaque top 19% hero band in portrait (`PlayerBackdrop.kt`), eliminating ~67 fps double-rendering beats against 30 fps animated covers; occluded `ShellScene` + `VisibleGlassLabels` skip drawing while settled behind the opaque full-screen player/lyrics (`RiffApp.kt`).
  - Animated cover `ExoPlayer` capped at 720p (`MAX_ANIMATED_VIDEO_SIZE = 720`) with a compact 4 MiB `DefaultLoadControl` (`2 s`–`6 s` buffer, `0` back-buffer) and latched-frame guard on `onSurfaceTextureUpdated`.
  - Lowered `RIFF_AHEAD_BYTES` from `48 MiB` to `16 MiB` (reducing Dalvik `.LOS` spikes while still fitting whole 8–10 min Opus tracks in RAM), capped Coil 3 memory cache at `12%` of app heap (`trimArtworkMemoryCache()` on `trimProcessMemory`), trimmed `backdropCache` from 24 to 10 entries, shortened `:solver` idle unbind from 10 min to 2 min (`SOLVER_IDLE_MS`), added 2-minute idle close + `Edition.trimMemory()` for Riff+'s ONNX `OrtBeatLogits` session, consolidated 3 duplicate `Settings.System.CONTENT_URI` volume observers into one filtered `SystemVolumeObserver`, and shared one Media3 `StandaloneDatabaseProvider` across audio and animated-artwork caches plus `SQLiteDatabase.releaseMemory()` on memory trim.

- Static checks (`static_checks.py` on `1078d12a`): **0 findings** across 440 files (73 reviewed sites, 395 raw measures in 31 screen files — lowered `PlayerPresentation.kt` to 50 and `ShellChrome.kt` to 6).
- Focused Home tests (`HomePageTest`, `HomeLiveShelfTest`, `HomeOfflineTest`, `HomePrefetchTest` on `1078d12a`): **26/26 PASS** on Riff+.
- Prior full PR lane (`pr-20261214T051316Z` on `29c8b5fb`): **PASS_LOCAL** on all 9 gates across both editions; prior clean candidate build (`29c8b5fb`): Riff `2,444` tests (`329` suites) & Riff+ `2,633` tests (`375` suites) **PASS_LOCAL**; emulator lanes on API 36 (`2a725a86`): Riff `82/82` & Riff+ `82/82` **PASS_LOCAL**.
- Signed candidate rebuild (`1078d12a`, `build-release-candidate.ps1 -Offline -SkipChecks -SkipClean`, `sourceState = clean`): release content checks, license audits (`266` / `267` deps), and `apksigner` pinned certificate (`e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`) **PASS** on both editions (`collect_results.py` marked `BLOCKED` because full unit/lint tasks were skipped on the fast rebuild per owner direction).

| File | Package, version | Size | SHA-256 |
|---|---|---:|---|
| `riff-0.50.0.apk` (Riff) | `com.musicglass.personal`, 0.50.0 (39) | 12.7 MiB (`13,336,738 B`) | `ce3f51a5fbbb38de77f88930cdaf500d5f29905c6074fd25780a6b4e2ee3c3f7` |
| `riff-plus-0.50.0.apk` (Riff+) | `com.musicglass.personal`, 0.50.0 (39) | 130.7 MiB (`137,078,319 B`) | `9fbda5e33f2b70ee34d514bee854d95ad0d009dce70e5a481e8c4c6b1936f454` |
| `Riff-0.50.0.msi` (Windows x64, unsigned) | `Riff`, 0.50.0 (`340df78d`, `riff-audio/2.27`) | 170.83 MiB (`179,130,592 B`) | `5c17fb2eacab8ba63ba89486c9e2e86af54a710f79c815bf6591587b156822ec` |

### Windows 0.50.0 verification (`desktop_first_play_handoff`, `340df78d`)

- Desktop lane (`verify.py --lane desktop --offline`, `desktop-20261214T114724Z`): **PASS_LOCAL** (`compile: PASS`, `unit: PASS` across all `2,330` tests including `DesignLintTest`, `MotionLintTest`, `MsiPolishRoundTest`, `:desktop-data:test`, and `:riff-sync:test`, `provider-jvm: PASS`).
- PR lane (`verify.py --lane pr`, `pr-20261214T120418Z`): **PASS_LOCAL** on all 9 gates across both Android editions (`script-tests`, `static` with 0 findings across 431 files, `build`, `artifactIdentity`, `jvm`, `lint`, `release-content`, `apk`, `solver-seam`).
- Package & PE audits on the ProGuard release image: `scripts/desktop/audit-package.py` **PASS** (`riff-audio/2.27`, `desktop.jar` SHA-256 `f8bd1251eebe12c0c92ae75d8fecab3c4eb3fa1949d183d3371cb48af815fa36`, test harness excluded, licenses/provenance matched); `scripts/desktop/audit-phase1-package.py` **PASS** (10 native libraries, x64 PE32+ Windows 10/11 system imports only).
- Interactive `RIFF_STARTUP_SAMPLER=1` verification on Windows 11 (Intel Iris Xe D3D12): Full Player open flight `20–49 ms` (0 slow frames), close `max=38 ms` (0 slow frames), reopen `max=30 ms` (frame `#0 = 12 ms`).
- Installed ProGuard MSI smoke test on Windows 11 (`Riff-0.50.0.msi`, 14 December 2026): **PASS** — owner verified clean install, warm AppCDS restart, smooth Full Player open/close, playback, tab navigation, and preserved user data in `%LOCALAPPDATA%\Riff\stable\`.
- Known Windows limits: installer is unsigned (Windows SmartScreen prompt expected) and in-app auto-updater stays off; 8-hour audio soak was not repeated for this UI/packaging polish pass.

### rc4 (13 December build, superseded by rc5)

**0.50.0-rc4** (rebuilt 13 December 2026 from commit `1e3ba696`, branch `redesign_control_panel_icons` rebased onto `phone-0.50.0-rc4` `02157673`, not pushed; APK output in `artifacts/release/0.50.0-rc4/`). Adds the owner-approved Direction A two-tone bottom navigation icons (`NavIcons.kt`), borderless full-bleed optical pause zoom (`1.05×` playing → `1.00×` paused, critically damped spring with sub-pixel settle threshold) on song covers, animated covers and video, and YouTube Music `gstatic.com` / `music.youtube.com` / protocol-relative mix artwork + header `thumbnailRenderer` fallback; all three were verified on the owner's physical phone (`10BE1D18C0000E5`) in a side-by-side debug build before rebuilding rc4.

- Static checks (`static_checks.py`): **0 findings** across 438 files.
- PR lane on `1e3ba696` (`verify.py --lane pr`): Riff **PASS_LOCAL** on all 9 gates; on Riff+, all gates except one unrelated Robolectric timing flake (`ArtistPageTest#playStartsTheSongsShownAndThenPauses`) passed, and `ArtistPageTest` passed 9/9 on rerun.
- Clean candidate build (`1e3ba696`, `build-release-candidate.ps1 -Offline`, `sourceState = clean`): Riff unit suite (`2,430` tests, 0 failures) & release lint **PASS**, Riff+ unit suite (`2,619` tests, 0 failures) & release lint **PASS**, release content check & license audit (`266` / `267` deps) **PASS**, `apksigner` pinned certificate (`e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`) verified on both, `collect_results.py` **PASS_LOCAL** on both editions (`com.musicglass.personal`, `0.50.0` (39)).

| File | Package, version | Size | SHA-256 |
|---|---|---:|---|
| `riff-0.50.0.apk` (Riff) | `com.musicglass.personal`, 0.50.0 (39) | 12.7 MiB (`13,321,666 B`) | `5d88898e54ac443e5c430407269772b77fd97869058881afaedd195591dff350` |
| `riff-plus-0.50.0.apk` (Riff+) | `com.musicglass.personal`, 0.50.0 (39) | 130.7 MiB (`137,047,003 B`) | `1a88fee32ebb7acb5b1901d6140d59689922b6d1080f1abfb00e82bd9d2cf7d0` |

### rc4, earlier 13 December build (superseded)

Rebuilt earlier on 13 December 2026 from commit `bae0fa82` (local branch `phone-0.50.0-rc4`, not pushed), in a clean worktree checkout (`sourceState = clean`, removed after verification; manifests and build log in `artifacts/quality/rc4-rebuild-20261213/`; lane results in `artifacts/quality/lanes/` and `artifacts/quality/evidence-bae0fa82/`). It is the morning rc4 (below) plus pinch to zoom in the full-screen video player with the full-screen lock and two 51 ms thuds, the smooth record background on artist pages (`TinyCover` softened), the Listen / Watch player's artist tap, and Home's stricter live shelf; each was approved on the owner's phone in a side-by-side debug build on 12 December.

- PR lane on `383151a8` (`pr-20261212T182024Z`): **FAIL** on release lint in both editions (`NonObservableLocale`: the zoom pill formatted with `Locale.getDefault()` in a composable), which also failed the build gate; every other gate passed. Fixed in `bae0fa82`.
- PR lane on `bae0fa82` (`pr-20261212T185508Z`): **PASS_LOCAL** on all 9 gates (unsigned Riff `12.69 MiB`, Baseline Profile packaged).
- Emulator lanes on `bae0fa82` (headless, network off): API 36 Riff `82/82` **PASS_LOCAL** (`emulator-20261212T193027Z`), Riff+ `82/82` **PASS_LOCAL** (`emulator-20261212T194532Z`); API 31 Riff `81/81` **PASS_LOCAL** (`emulator-20261212T200031Z`), Riff+ `81/81` **PASS_LOCAL** (`emulator-20261212T201114Z`). The new `ZoomedSurfaceDeviceTest` (a zoomed video surface draws past its fit box) ran in all four. API 31 runs one class fewer (`DownloadTimeLimitDeviceTest` starts at API 35). The crossfade flake seen on the morning build did not recur.
- Clean worktree candidate build (`bae0fa82`, `build-release-candidate.ps1 -Offline`): Riff unit suite (`2,420` tests, 0 failures) & release lint **PASS**, Riff+ unit suite (`2,609` tests, 0 failures) & release lint **PASS**, release content check & license audit **PASS**, `apksigner` pinned certificate (`e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`) verified on both, `com.musicglass.personal`, `0.50.0` (39).
- Not run for this build: the 0.45.0 in-place upgrade trial (rc4 changes no manifest, packaging or stored data format; rc3's trial stands) and any benchmark or phone timing. The owner's phone was not used; it still has the morning rc4 Riff+.

| File | Package, version | Size | SHA-256 |
|---|---|---:|---|
| `riff-0.50.0.apk` (Riff) | `com.musicglass.personal`, 0.50.0 (39) | 12.7 MiB (`13,321,670 B`) | `5b01c353a6a1fa290e991699c0c52803bcb2e09fc4e7a1b01b8e125f629f0669` |
| `riff-plus-0.50.0.apk` (Riff+) | `com.musicglass.personal`, 0.50.0 (39) | 130.7 MiB (`137,047,003 B`) | `df59e72f874164bf7de91d3a1db3941b896f93384b2a6479e85e2e1df9bdd466` |

### rc4, morning build (superseded)

The morning **0.50.0-rc4** build (chosen over rc3 by the owner on 12 December; superseded the same night), built on 12 December 2026 from commit `270cb71a` (local branch `phone-0.50.0-rc4`, not pushed), in a clean worktree checkout (`sourceState = clean`, removed after verification; APK output cleared on 13 December, commit `186b510c` is in rc4's branch). It is rc3 plus the Android performance audit of 12 December ([performance-audit-android-2026-12-12.md](performance-audit-android-2026-12-12.md)): memory released on `onTrimMemory` (main process only), the start-up preference files read off the main thread, the Search one-kind grid as lazy rows, the Living backdrop clock sleeping between its 30 fps steps, the animated cover's still picture dropped once the video is shown, the lyrics/peaks/HTTP clients sharing the artwork client's connection pool, and a Baseline Profile regenerated for the 0.50.0 screens (94,058 rules; the benchmark journeys waited for Home's removed "Speed dial" heading and are fixed).

- PR lane on `270cb71a` (`pr-20261212T012850Z`): **PASS_LOCAL** on all 9 gates (unsigned Riff `12.67 MiB`, Baseline Profile packaged). A first run was cut off by a laptop restart with every finished gate passing.
- Emulator lanes on API 36 (`riff-glass-36`, headless, network off): Riff `81/81` **PASS_LOCAL** (`emulator-20261212T033714Z`), Riff+ `81/81` **PASS_LOCAL** (`emulator-20261212T034914Z`). Riff's first run (`emulator-20261212T023948Z`) failed only `CrossfadeFixtureDeviceTest#selectingAnotherSongDuringABlendEndsIt` (the outgoing copy not released within 10 s); on the same emulator the unchanged rc3 source failed that test 2 of 5 times alone and `aTwelveSecondBlendIsGradualAndPutsTheLevelBack` 1 of 3 class runs, so it is an emulator timing flake that predates rc4. No API 31 run and no upgrade trial for rc4: nothing in rc4 touches packaging, the manifest or stored data formats.
- Clean worktree candidate build (`270cb71a`, `build-release-candidate.ps1 -Offline`): Riff unit suite (`2,404` tests, 0 failures) & release lint **PASS**, Riff+ unit suite (`2,593` tests, 0 failures) & release lint **PASS**, release content check & license audit **PASS**, `apksigner` pinned certificate (`e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`) verified on both, `com.musicglass.personal`, `0.50.0` (39).
- No benchmark or phone timing for rc4: the owner's phone was not used. Run `verify.py --lane benchmark` on it and compare with the 23 November table in `docs/quality/performance.md`.

| File | Package, version | Size | SHA-256 |
|---|---|---:|---|
| `riff-0.50.0.apk` (Riff) | `com.musicglass.personal`, 0.50.0 (39) | 12.7 MiB (`13,304,038 B`) | `ab891bcaaf250e092dd53f387544826094fee72451a67c3beeeb3616a365b0cc` |
| `riff-plus-0.50.0.apk` (Riff+) | `com.musicglass.personal`, 0.50.0 (39) | 130.7 MiB (`137,045,751 B`) | `eab17f001cc9f2476c9a95d2b92ef90bc8cf9f30a3e6da797b18017c0f2f4280` |

### rc3

**0.50.0-rc3**, rebuilt on 11 December 2026 from commit `a54f803b` (local branch `phone-0.50.0-rc3`, not pushed), in a clean worktree checkout (`sourceState = clean`, removed after verification; APK output cleared on 13 December, commits in rc4's branch). It replaces rc2 (`7b083ba4`, 6 December) and the first rc3 build of the same morning (`faea004b`, which lacked Gemini's fixes; its files are no longer in the folder). It adds the 10 December work (the Wi-Fi sync restyle, the sideways player, Most replayed and QR pairing in Riff) and Gemini's 9 December fixes (`880e66d3`: animated album artwork, centred album titles, backdrop, queue and player fixes), without Gemini's own Wi-Fi sync screen (owner, 11 December: the 10 December one stays), plus the queue tap fix `a54f803b`.

- PR lane on `faea004b` (`pr-20261210T204138Z`): **PASS_LOCAL** on all 9 gates (Riff `2,392`, Riff+ `2,581` tests). Its first run (`pr-20261210T185436Z`) failed and was fixed in `faea004b`: two files over the static-check limits, a lint indentation error, sideways-player touch targets under 48 dp at large text, a test still looking for the QR guard in its Riff+ file, and the release-content check not yet expecting the camera permission in Riff.
- PR lane on `880e66d3` (`pr-20261211T031857Z`): every gate passed except the unit suites, where `QueueRemovalTest#visibleRemoveButtonRemovesOnlyTheSelectedOccurrence` failed in both editions: Gemini's queue bar blocked taps on its whole full-width box. Fixed in `a54f803b` (only the bar row blocks); `QueueRemovalTest` and `QueuePageTest` then passed in both editions, and the candidate build below reran both full suites and release lint. The full PR lane was not rerun on `a54f803b`.
- Emulator lanes (`a54f803b`, headless, network off):
  - Riff and Riff+ on Android 16 (API 36): `81/81` **PASS_LOCAL** each (`emulator-20261211T055334Z`, `emulator-20261211T060718Z`).
  - Riff on Android 12 (API 31): run 1 (`emulator-20261211T050727Z`) failed three crossfade timing tests (blends ran at about half real time) and `PlayerFixesDeviceTest#aSlowSlideUpShowsOneTitle` (a capture differed from the mini player at rest); run 2 (`emulator-20261211T062617Z`) passed all of those and failed only the Documents backup test.
  - Riff+ on Android 12 (API 31): run 1 (`emulator-20261211T053111Z`) failed two crossfade tests; run 2 (`emulator-20261211T064148Z`) passed them and failed only the Documents backup test.
  - `OwnerFeaturesDeviceTest#theBackupWritesReadsAndRemovesItsFilesInDocuments` (`Failed(files=1)`) fails only after the rest of the suite has run (it also failed once on `faea004b`, before Gemini's fixes); alone and with its own class it passes on the same emulator (`failed=0`). Treated as a test-order flake, not fixed. Every other test passed in at least one run on each emulator.
- Clean worktree candidate build (`a54f803b`, `build-release-candidate.ps1 -Offline`): Riff unit suite (`2,399` tests, 0 failures) & release lint **PASS**, Riff+ unit suite (`2,588` tests, 0 failures) & release lint **PASS**, release content check & license audit (`267` deps) **PASS**, `apksigner` pinned certificate (`e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`) verified, `com.musicglass.personal`, `0.50.0` (39), minSdk 30.
- In-place `0.45.0 -> 0.50.0-rc3` upgrade on API 31 emulator (`riff-glass-31`), from a device with no earlier record of the package: `riff-0.45.0.apk -> riff-0.50.0.apk -> riff-plus-0.50.0.apk` installed in place keeping `firstInstallTime`, version upgraded `38 -> 39`, on-device `base.apk` SHA-256 digests matched `SHA256SUMS.txt`, and Riff cold-launched with no crash (`2,010 ms`; 0.45.0 took `2,020 ms` on the same run).
- Toybox checks were not rerun for rc3: nothing under Toybox changed after rc2.

| File | Package, version | Size | SHA-256 |
|---|---|---:|---|
| `riff-0.50.0.apk` (Riff) | `com.musicglass.personal`, 0.50.0 (39) | 12.7 MiB (`13,304,038 B`) | `7bf7ad6514b1fee6e99515fe8f3639e5298a1d5dcc50f87097882be6b62ddea9` |
| `riff-plus-0.50.0.apk` (Riff+) | `com.musicglass.personal`, 0.50.0 (39) | 130.7 MiB (`137,029,367 B`) | `ffba9ed655c815014f31d923bc858e1358cbeb8dfee84a556534046b0ed1f96f` |

## Verifying a package

Check the files against `artifacts/release/0.50.0/SHA256SUMS.txt`, and check each APK's signature with `apksigner verify --print-certs` against the pinned SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`.
