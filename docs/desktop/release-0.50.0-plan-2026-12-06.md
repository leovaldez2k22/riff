# Riff Desktop: 0.50.0 Parity Implementation Plan (Excluding Riff Wrapped)

Date: 6 December 2026  
Baseline observed: `:desktop` / `:desktop-data` / `:riff-sync` / `native/` are at `0.45.0` (`desktop/build.gradle.kts` `riffDesktopVersion = "0.45.0"`); mobile (`:app`) `0.50.0` (`versionCode = 39`, `versionName = "0.50.0"`) spans 116 non-merge commits since `v0.45.0` (`5ab66979..5bab9481`), none of which modified desktop files.  
Status: **Draft plan only — no code changes made; owner gates in Section 1 must be answered before Phases 3 and 7.**

---

## 0. Scope Triage: Mobile `0.50.0` -> Desktop Mapping

| Category | Mobile `0.50.0` Item | Desktop Disposition |
|---|---|---|
| **Explicitly Excluded** | **Riff Wrapped / Toybox** (`Toybox*`, `assets/toybox/`, recap card/notification/story ring) | **Exclude completely** (omit Wrapped entry points on Home and Encore). |
| **Android-Only / N/A** | Android 11 vibration crash (`UiHaptics`), Android 12 stale RenderEffect (`RiffKyantBackdrop`), 8 Android launcher `AppWidget`s (`RiffWidgets` — optional native polish in `RiffTrayWindow` / `MiniPlayer` only), ML Kit face crop (already removed in `b3af9e32`) | **Skip** Android-only internals; port desktop **SMTC cover preload** parity where applicable. |
| **Owner / Architecture Gates** | **Video playback** (Podcasts/Radio Watch, Shared Full-Screen Player, 1080p `VideoQuality`, Artist video Watch, Animated Covers HLS/MP4 video), **SF Pro Display** font, **Apple Music / TIDAL** hosts, **Home Update Pop-up** | **Resolve Gates 1–4** in Section 1 before coding video, font, or new host integrations. |
| **Direct Port / Adapt** | `PlainPlayers` (`tcl` live station fix), song-in-podcast classification, music-video track flag, sound-only live radio & live edge, `0.88x` text scale, Two-tone `PlayerIcons` + output heuristics, `ProviderCardFacts` + `PlayCountEnricher` + `RecordDetails`, **Living Player Backdrop + Riff+ Bass Pulse**, **Queue** progressive rows + start times, **Artist page** + **See all** (`DriftField` + Posters), **Album/Playlist** length + play counts, **Home** title + Dark glow + shelves, **Search** Dark glow + tag-scroll + best match + artist tap + recent pictures, **Library** Drift/List + shortcuts, **Radio Building** + **Podcasts Film Stage/Progress/Chapters**, **Encore Heap** + clock + facts + coins, **Animated Covers** cache/providers | **Implement across Phases 1–9 below.** |

---

## 1. Owner Gates & Architectural Decisions (Resolve Before Phase 3 / 7)

1. **Gate 1 — Video Decoding & Watch Mode (`PLAN.md` D9 vs `0.50.0` Watch & Animated Covers):**
   - *Current state:* `PLAN.md` D9 excluded video on desktop; `scripts/desktop/build-ffmpeg-audio-only.sh` strips video/`swscale`, `native/riff-audio/riff_audio.cpp` opens `AVMEDIA_TYPE_AUDIO` only, and `desktop/build.gradle.kts` copies only audio FFmpeg DLLs (`avutil-60.dll`, `swresample-6.dll`, `avcodec-62.dll`, `avformat-62.dll`).
   - *Decision needed:*
     - **Option A (Full Video Parity):** Add a Windows video decode path—either **Windows Media Foundation (`IMFSourceReader`)** in C++ (`native/riff-windows`) for H.264/HEVC/AV1 MP4/HLS without bloating FFmpeg, *or* enable video decoders + `swscale` in FFmpeg—feeding Skiko `ImageBitmap` frames for **Podcasts Watch**, **Radio Watch**, **Full-Screen Theater Player**, **Artist Video Watch**, and **Animated Covers**. (Note: native/audio worker changes trigger the native & 8-hour soak gate.)
     - **Option B (Audio-Only Watch Alternative):** Keep D9 audio-only on desktop; port **Animated Covers** only if Media Foundation/WebView2 video is chosen, or ship **Living Backdrop** only, and build the **Podcasts Film Stage** (320×180 storyboards, chapters, progress, duration ruler) and **Radio Building** in **Listen-only** mode.
2. **Gate 2 — Typography: SF Pro Display vs Satoshi (`d0e363b9` vs `copyRiffFont`):**
   - Mobile switched permanently to `app/src/main/res/font/sf_pro_display_*.otf`. Desktop uses git-ignored `local-fonts/Satoshi-Variable.ttf` (ITF Free Font License 2.0) + `RiffClearType` (`desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/RiffTypography.kt`).
   - *Decision needed:* Keep **Satoshi Variable** on Windows (at the new `0.88x` scale, avoiding Apple SF Pro licensing restrictions on non-Apple redistribution) or adopt `sf_pro_display_*.otf` in `local-fonts/`.
3. **Gate 3 — External Network Hosts & Privacy/SBOM Updates (`PLAN.md` D14):**
   - Confirm extending Android `0.50.0` D14 approvals to desktop and updating `docs/privacy.md` and `docs/desktop/sbom.md` for:
     - **Animated Covers (cookie-free):** `music.apple.com`, `amp-api.music.apple.com`, `*.mzstatic.com`, `*.apple.com`, `api.tidal.com`, `resources.tidal.com`, `*.tidal.com`.
     - **PlayCountEnricher:** anonymous/public `music.youtube.com/youtubei/v1/next`, `music/get_queue`, `player`.
4. **Gate 4 — Home Update Pop-up (`UpdatePrompt` vs `PLAN.md` Task 11.5/11.9):**
   - `desktop/src/main/kotlin/com/musicglass/desktop/ui/UpdateNotice.kt` sets `UpdateNoticePolicy.ENABLED_BY_DEFAULT = false` until Task 11.9 proves the native bootstrapper.
   - *Decision needed:* Port the new frosted Home `UpdatePrompt` (`Update`, `Later`, `Skip this version`) **dormant behind Task 11.5**, or enable **passive release-link mode** (opening the GitHub release page like non-installable Android builds).

---

## 2. Rules Inherited From `AGENTS.md` & `PLAN.md`

- **Screen hold:** Do not launch, activate, or automate visible desktop GUI windows during implementation; use headless tests, `:desktop:renderGallery`, `:desktop:auditSweep`, and `:desktop:auditWalk`.
- **Gradle toolchain on Windows:** Point `JAVA_HOME` to `.toolchain\jdk-21*` and `GRADLE_USER_HOME` to `.toolchain\gradle-user-home`, running with `-PriffDesktop=true --offline`.
- **Android stays untouched:** Do not edit `:app` or `:benchmark`; only read shared token/accent sources (`DesignTokens.kt`, `Appearance.kt`) via `desktop/build.gradle.kts`.
- **Single desktop edition (`PLAN.md` D13):** Ship all Riff and Riff+ features in the single desktop build; do not split editions.
- **No fake success / preserve invariants:** Keep `PersistentAudioBlocks` SHA-256 verification, `WorkerMusicSessions` scope isolation, Float32 DSP quality, and URL/PII redaction intact.

---

## 3. Phased Implementation Plan

### Phase 0 — Baseline, Token Sync & Desktop `0.50.0` Scaffolding
- Record pre-change desktop baselines:
  - `.\gradlew.bat -PriffDesktop=true :desktop:test :desktop-data:test :riff-sync:test :desktop:verifyProviderJvm --offline`
  - `.\gradlew.bat -PriffDesktop=true :desktop:renderGallery :desktop:auditSweep --offline`
- Prepare version bump `riffDesktopVersion = "0.50.0"` in `desktop/build.gradle.kts` (applied at release prep in Phase 9 per `PLAN.md`).

### Phase 1 — Critical Playback, Live Station & Provider Fixes (Immediate High-ROI)
Fixes `0.45.0` desktop reliability bugs uncovered during mobile `0.50.0`:
1. **`PlainPlayers` (`_tcl` player fix, `ae64d0ef`):**
   - Port `app/src/main/java/com/musicglass/personal/PlainPlayers.kt` and wrap `YtConfigParserImpl` in `desktop/src/main/kotlin/com/musicglass/desktop/DesktopProvider.kt` so `player_ias_tcl` URLs resolve as plain `player_ias` (`signatureTimestamp / 1000`), eliminating ~50% random live-station cold-start failures.
2. **Song-in-Podcast Misclassification (`c273fcb3`):**
   - Update `desktop/src/main/kotlin/com/musicglass/desktop/DesktopCatalogParser.kt` so `MUSIC_VIDEO_TYPE_PODCAST_EPISODE` items that name an artist and have no podcast show (`albumId` not `MPSP*`) remain `CatalogKind.Song` (counted in Encore, played as music), and normalize restored saved queues in `DesktopSessionRepository`.
3. **Music Video Flags & Audio/Video Track Selection (`e2d95348`):**
   - Preserve `musicVideo` and `isMusic` flags cleanly through queue/playback handoff (plus `Play as a song` action).
4. **Live Stations Sound-Only Default, Live Edge & Payload Reduction (`e1107291`, `4ff77aad`, `fb718116`):**
   - Port `LiveSound` / `YouTubeHlsManifest` live-edge rules so stations start at live instead of hours behind (`position 0`), track DVR window + `behindLiveMs`, and support `seekToLive()`.
   - Default stations to audio-only when signed in (remembering 403 refusal for 7 days) and lowest-overhead stream when signed out, plus cached Radio building snapshot (`~2 MB` vs `~11 MB` cold open).
5. **"See all" / Lazy List Key Safety (`36f9baf2`):**
   - Audit every `LazyColumn` / `RiffAdaptiveGrid` key across `CollectionPage`, `CatalogBrowserStage`, `LibraryStage`, and `ArtistPage` for unique composite keys when YouTube repeats `browseId`s, and auto-fetch page 2 when page 1 does not fill the viewport.
6. **SMTC Artwork Preload (`9064f0b8` parity):**
   - Pre-resolve/cache the next queue entry's artwork in `ArtworkRepository` / `DesktopOSCoordinator` so Windows SMTC (`native/riff-windows/riff_windows.cpp`) updates title + cover atomically without late thumbnail lag.

### Phase 2 — Shared Groundwork: Typography (`0.88x`), Two-Tone Icons, Card Facts & `DriftField`
1. **Global `0.88x` Type Scale (`0f63a37b`):**
   - Sync `RIFF_TYPE_SCALE = 0.88f` from `app/src/main/java/com/musicglass/personal/DesignTokens.kt` via `:desktop:generateCanonicalTokens`, scale desktop styles in `desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/RiffText.kt` and desktop `*Tokens.kt` files, and apply Gate 2 font choice (`Satoshi` vs `SF Pro Display`).
2. **Two-Tone Player & Output Icons (`5e2015dc`):**
   - Port `app/src/main/java/com/musicglass/personal/PlayerIcons.kt` (`Lyrics`, `Queue`, `Phone`, `Speaker`, `Headphones`, `WirelessEarphones`, `WiredEarphones`, `Laptop`, `Tv`, `Cast`) into desktop `RiffIcons` / `PlayerIcons.kt`.
   - Extend `desktop/src/main/kotlin/com/musicglass/desktop/AudioEndpoints.kt` + `native/riff-audio/riff_audio.cpp` (`PKEY_AudioEndpoint_FormFactor` + friendly-name matching) to classify Windows outputs into `Speaker`, `Headphones`, `WirelessEarphones`, `WiredEarphones`, `Laptop`, and `Tv`.
3. **Catalog Facts, `RecordDetails` & `PlayCountEnricher` (`af48b289`, `279c05f1`, `8759d6c3`):**
   - Port `app/src/main/java/com/musicglass/personal/ProviderCardFacts.kt` (`CardFacts`, `ArtistHeader`, `ArtistSections`, `playShares`) and `shelf.strapline` into `DesktopCatalogParser.kt` & `DesktopCatalog.kt` (backward-compatible with cached JSON).
   - Port `RecordDetails.kt` (bounded in-memory/page-cached album tracklist, count, length, plays; max 2 concurrent requests, cancelled on fast browse).
   - Port `app/src/main/java/com/musicglass/personal/PlayCountEnricher.kt` over desktop's HTTP client (`music/get_queue` + deduplicated album `browse` + bounded `player` fallback) with a non-cancelling background scope for albums, playlists, and Home shelves.
4. **Scoped Page Colour & Reusable `DriftField`:**
   - Extend `desktop/src/main/kotlin/com/musicglass/desktop/ui/theme/ShellBackdrop.kt` so cover-driven pages (`ArtistPage`, `DriftField`, `QueuePanel`, `PodcastsStage`, active `HomeMood`) can smoothly animate `LocalPageTint` while keeping **Home**, **Search**, and **Library** on **Dark glow** (`ShellBackground.Glow`) by default.
   - Port `DriftLayout.kt` + `DriftField.kt` with **desktop input parity** (mouse click-drag + inertia flick + scroll-wheel pan/zoom + arrow-key navigation + NVDA/TalkBack accessible list fallback).

### Phase 3 — Living Player Background, Riff+ Bass Pulse & Animated Covers
1. **Living Player Background & Bass Pulse (`LivingBackdrop.kt`, `ArtworkPulse.kt`, `60a6f2ad`):**
   - Port `quadrantAnchors`, `mixLivingAnchors` (smooth palette cross-fade, per-address colour cache, fixed scrim brushes, single draw pass per frame from the 6 Dec fix), and Skiko `org.jetbrains.skia.RuntimeEffect` (desktop already compiles SkSL via `desktop/src/main/resources/shaders/riff-glass.sksl`) with radial gradient fallback, capped at 30 fps and 0 fps when paused / minimized / reduced-motion / `videoCoverAlpha >= 0.99f`.
   - Wire `ArtworkPulse` (45–160 Hz post-EQ low-pass RMS + peak EMA) to desktop's *existing* post-mix `DesktopVisualizerTap` (`desktop/src/main/kotlin/com/musicglass/desktop/DesktopVisualizer.kt`) using ref-counted `acquire()/release()` so `VisualizerStrip` and `ArtworkPulse` coexist cleanly.
   - Add `livingBackdrop: Boolean = true` to `desktop/src/main/kotlin/com/musicglass/desktop/host/SettingsStore.kt`, **Settings -> Look & feel** (`SettingsStage.kt`), and portable backup export/import (`DesktopBackupExport.kt`, `DesktopBackupImport.kt`).
2. **Animated Covers (contingent on Gate 1 video surface + Gate 3 Apple/TIDAL hosts):**
   - Port `AnimatedArtworkModels.kt`, cookie-free `AnimatedArtworkProviders.kt` (Apple Music JWT + TIDAL UUID endpoints with strict redirect allowlist), `AnimatedArtworkCache.kt` (`audio-cache` sibling `animated-artwork-v1`, 150 MiB LRU + 2 GiB free-space floor + `animated-artwork-urls-v1.tsv` + daily 04:00 local-time clear), and `AnimatedArtworkRepository.kt` (350 ms settle debounce, offline cached playback).
   - Wire `HeroArtwork` silent video surface into `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/FullPlayer.kt` & `FullPlayerBackdrop.kt`, plus `animatedCovers = true` / `animatedCoversWifiOnly = false` in `SettingsStage.kt` (excluded from portable backup export) and **Animated covers** clear row in `StorageSettingsCard.kt` + account deletion.

### Phase 4 — Queue Overhaul (`QueuePanel.kt`, `QueueTime.kt`)
- Port progressive queue row sizing (current playing track largest, next 3 stepping down, remainder compact) while keeping `LazyColumn` smooth for 1,000+ rows.
- Update `desktop/src/main/kotlin/com/musicglass/desktop/ui/player/QueuePanel.kt` drag target math for unequal row heights and support hold-anywhere-to-drag alongside handle drag.
- Port real-time start times (`QueueTime` considering playback speed, hiding when paused/unknown/repeat-one), footer remaining/end-time summary, `"Autoplay"` section grouping, song-tinted queue backdrop, and matched shuffle/repeat icons (`f57d8628`).

### Phase 5 — Artist Page, "See all" (Drift & Posters) & Album/Playlist Pages
1. **Artist Page (`desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/ArtistPage.kt`):**
   - Rebuild around: shrinking sticky header + smooth hero-name crossfade (`6.3`), Play / Shuffle / Radio / monthly audience; Top 5 songs with blurred cover + smooth anti-aliased vertical-gradient play bars (`6.1`) + `"Most played"` + live playing equalizer; interactive **Record Shelf** (`Albums` / `Singles & EPs` toggle, spinning disc peek, click-to-flip showing 8 songs + plays/length + `"All N songs"`, lazy `RecordDetails`); wide 16:9 Videos/Live shelf (opening Watch under Gate 1 or audio + Watch menu fallback, keeping `Play as a song`); Similar artists & Biography.
2. **"See all" Screen (`CatalogBrowserStage` / new `ArtistShelfStage`):**
   - Port **Drift** (default, Popular order, spiral field, click/Enter lifts record card with disc + top 4 songs + Play) + **Posters** (cover fading into colour band, `Albums / Singles & EPs` toggle, Popular / Newest / A to Z / Colour orders with A to Z in Posters only, `"100+"` pagination, keyboard/NVDA defaulting to Posters list).
3. **Album & Playlist Pages (`desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/CollectionPage.kt`):**
   - Keep desktop's `9:7` layout intact and add **track length** + **YouTube public play count** (`PlayCountEnricher`) per row (`7.1`, `0e847141`, `8759d6c3`).

### Phase 6 — Home, Search & Library Overhauls
1. **Home (`desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/HomeStage.kt`):**
   - Keep `"Home"` title above greeting + Moods button (`2.4`); set default backdrop to **Dark glow** (`ShellBackground.Glow`, `2.1`) while letting an active Mood colour the page (`HomeMoods` sheet with cover tiles); keep **Speed dial** unchanged; rebuild shelves below (`Mixes for you`, `Quick picks` 4-row pages + `Play all`, `Forgotten favourites` grey until scrolled into view, `Albums for you` large covers, straplines, secondary grey `#ADB0BF` subtitles + play counts `2.3`). *(Confirm with owner whether desktop keeps or retires `MoodPhotos`.)*
2. **Search (`desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/SearchStage.kt`):**
   - Default to **Dark glow** (`5.3`); make category pills scroll smoothly (`animateScrollToItem`) to matching shelf headings in `"All"` mode (`5.4`); compact song rows & smaller recent artist cards (`5.2`, `5.5`); growing **Best Match** hero card + `"Also called …"` disambiguation; **clickable artist names** across every Search result/recent card opening `ArtistPage` (`5.1`, `c95553e8`); persist recent-find artwork/kind/id per account in SQLite (`desktop-data`, max 30, excluded from `riff-sync` & portable export for backward wire compatibility).
3. **Library (`desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/LibraryStage.kt`):**
   - Add **Drift Field** view beside desktop's existing **List / `LibraryTable`** view (preserving fast 50k-row desktop table sorting/multi-select); keep `History`, `Downloads`, `On this PC`, `Encore` shortcuts always visible; ensure `Liked songs` appears cleanly without duplicates, `Playlists on this PC` stays separated from YouTube playlists, and signed-out `All` pills keep >= 48 dp separation (`436f267a`).

### Phase 7 — Radio Building, Podcasts Film Stage & Shared Video Player
1. **Radio (`desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/RadioStage.kt` + `catalog/RadioCatalog.kt`):**
   - Port `app/src/main/java/com/musicglass/personal/RadioStations.kt` refreshed channels, title-based floor sorting, listener counts, and cached building snapshot.
   - Build **Radio Building** (lit/dark windows per floor, day/dusk/night sky, floor jump pills, `Your rooms` saved in SQLite by handle + title) + **Radio Room** (`DRIFT_SPEED = 0.0425f` live thumbnail pan, draggable Kyant liquid-glass `Listen / Watch` pill `9f777606`, on-player output/volume controls, deep-pink **LIVE** badge + **`Go live`** button when > 30 s behind live edge).
2. **Podcasts (`desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/PodcastsStage.kt` + `desktop-data/src/main/sqldelight/com/musicglass/data/Library.sq`):**
   - Add `episode_progress` table (`desktop-data` schema migration) + `EpisodeProgressRepository` (10 s checkpoints, pause/skip/close saves, cleared with history, included in portable export).
   - Port `app/src/main/java/com/musicglass/personal/EpisodeDetails.kt` (storyboard `FrameLevel` sheets + description `chapters`), **Podcast Film Stage** (endless newest-episode carousel + interactive storyboard film strip + **"Carry on"** shelf + **"How long have you got?"** duration ruler + Show page with episode progress bars), and **Episode Player** (`-15s / +30s`, storyboard seek bar with chapters, speed, output/volume controls, Listen/Watch pill with `"Sound only"` detection when frames don't vary).
3. **Desktop Theater / Full-Screen Video Player & Settings (if Gate 1 approves Watch):**
   - Port `FullScreenPlayer.kt` & `PlaybackMode.kt` adapted for desktop mouse + keyboard (`Space` play/pause, `Left/Right` or double-click `-15s/+30s` total, pink timeline with hover storyboard preview + chapter ticks, auto-hide controls after 3 s, quality **1080p default** Auto..144p with immediate buffer flush, captions, speed, sleep timer, sound-only, `Go live`, `Esc`/drag exit) + **Video quality** in **Settings -> Downloads & data**.

### Phase 8 — Encore Overhaul (Without Wrapped / Toybox)
- Port `HeapPhysics.kt` (pure Kotlin 14-body solver settling to 0% CPU at rest) into `desktop/src/main/kotlin/com/musicglass/desktop/ui/screens/EncorePage.kt` with mouse pick-up, throw, and click-to-inspect (omitting phone tilt sensor & Toybox story card/ring).
- Add period & kind switches (`Songs`, `Albums`, `Artists`, optional `Genres`), comparative cutoff vs prior period in `:desktop-data` (`EncoreRepository`), and the redrawn lower half: **Biggest day**, interactive **24-hour Clock (`EncoreDial`)**, **Fact cards** (`Only you did this`, Night owl, Early bird, Loyal, Explorer, streaks), **Top lists**, **Week heat map**, **Calendar of covers**, **On this day**, **Sources breakdown**, **Milestones / Coins** (`100`, `10,000` plays, `10` artists, `3` & `7` day streaks), and **Encore Settings sheet** (weekly goal, Find genres progress).

### Phase 9 — Desktop Update Pop-up, Polish, Docs & Verification
1. **Home Update Pop-up (`desktop/src/main/kotlin/com/musicglass/desktop/ui/UpdateNotice.kt`):** Port `UpdatePrompt` frosted modal (`Update`, `Later`, `Skip this version`, shown once Home is unobstructed) per Gate 4.
2. **Optional Desktop Polish (Widget Visual Equivalent):** Refresh `RiffTrayWindow.kt` / `MiniPlayer.kt` with the new two-tone output icon and optional Up Next / Speed Dial peek to mirror the `0.50.0` widget refresh natively on Windows.
3. **Docs & Release Bump:** Set `riffDesktopVersion = "0.50.0"` in `desktop/build.gradle.kts`; update `docs/desktop/parity-register.md`, `docs/desktop/ported-files.json`, `docs/desktop/sbom.md`, `docs/privacy.md`, `desktop/src/main/resources/whats-new.md`, and `CHANGELOG.md`.
4. **Verification Gates (Headless First, Holding Screen/Listening Until Owner Approves):**
   - `.\gradlew.bat -PriffDesktop=true :desktop:test :desktop-data:test :riff-sync:test :desktop:verifyProviderJvm --offline`
   - `.\gradlew.bat -PriffDesktop=true :desktop:largeLibraryTimingTest :desktop:lyricsSearchTimingTest :desktop:preparedNextTimingTest --offline`
   - `python scripts/quality/verify.py --lane pr`
   - Headless UI/a11y/package verification: `:desktop:renderGallery`, `:desktop:auditSweep`, `:desktop:auditWalk`, `python -I scripts/desktop/audit-package.py`
   - **If Gate 1 modifies `native/riff-audio/` or FFmpeg DLLs:** `:desktop:nativeAudioTest`, `:desktop:nativeCodecTest`, 8-hour `:desktop:stageSoakRuntime` soak, and `:desktop:packageRiffMsi` clean-machine verification.
