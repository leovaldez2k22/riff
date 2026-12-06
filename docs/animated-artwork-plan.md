# Implementation Plan: Hybrid Animated Cover Art & Living Backdrop ("Both Together")

**Date:** 4 December 2026 (anchors verified & synced 5 December 2026 on `phone-0.46.0` after 0.46.0 review overhaul)  
**Target:** Android (`:app`, both `riff` and `plus` editions, `minSdk = 30` / `targetSdk = 36`)  
**Operating Cost:** **\$0** (zero servers, zero paid API keys, **0 KB** of new third-party Gradle libraries)  
**Working Branch:** `phone-0.46.0` (clean commits after Part A bug fixes)

---

## 1. Feature Behavior & Visual Contract (Zero Ambiguity)

When Now Playing (`NowPlayingPanel` in `app/src/main/java/com/musicglass/personal/NowPlaying.kt`, L216) is open on a song (`!state.video && !state.live`), Riff uses a deterministic **two-layer hybrid system**:

```mermaid
flowchart TD
    A["Song Playing in Now Playing (!video && !live)"] --> B{"Reduce Motion OR Power Saver OR Paused OR Queue Open OR Dragging?"}
    B -->|Yes| C["Static Mode: Sharp Cover + Static 6x6 Mesh Backdrop (0 fps)"]
    B -->|No| D{"Animated Covers Opt-In ON & Track is 'yt:*'?"}
    D -->|No| E["Living Backdrop Active: Liquid Colour Mesh Drift (+ Riff+ Bass Pulse)"]
    D -->|Yes| F["Check Disk Cache first; if uncached & network allowed, query Apple Music -> TIDAL"]
    F -->|Validated Video Found & First Frame Latched| G["Official Animated Cover Fades In (300 ms); Living Backdrop Settles to Still (0 fps)"]
    F -->|While Loading / No Match / Offline / Error| E
```

### 1.1 Layer 1 — Official Animated Cover Art (Top Hero Box)
* **When active:** Only when the user turns on **Settings → Look and feel → Animated covers** (default `true` since 5 Dec 2026), the playing item is a catalog song (`state.mediaId.startsWith("yt:")`, `!state.video`, `!state.live`), and motion is permitted.
* **Lookup cascade (\$0, zero user login):**
  1. **Local disk cache check (`AnimatedArtworkCache`):** If this `videoId` already has a resolved URL in `animated-artwork-urls-v1.tsv` **and** its video bytes are cached on disk, play immediately from disk—even offline or on mobile data.
  2. **Network guard:** If not cached on disk, proceed only when `networkConditions().validated` is `true`, Data Saver (`dataSaverOn(context)`) is `false`, and either `animatedCoversWifiOnly` is `false` or `networkConditions().unmetered` is `true`.
  3. **Provider 1 — Apple Music Web Catalog (`AppleMusicArtworkProvider`):** Highest official sleeve coverage; returns silent multi-bitrate HLS `.m3u8` (`1:1` square primary, `3:4` tall fallback).
  4. **Provider 2 — TIDAL Public Embed Catalog (`TidalArtworkProvider`):** Fallback when Apple Music misses or is in backoff; returns silent progressive `1280×1280.mp4` (`1:1` square).
  5. **Explicit exclusion:** **No Spotify `sp_dc` cookie or offscreen WebView harvesting** is built, preserving Riff's strict account/cookie boundary (`docs/privacy.md` L89).
* **Seamless visual handoff:**
  * Static `PlayerArtwork` (`PlayerArtwork.kt` L28) always renders immediately at `alpha = 1f`.
  * Once the silent secondary `ExoPlayer` latches a verified video frame onto `TextureView`, the video cross-fades from `0f -> 1f` using `GlassMotion.timed(GlassMotion.artworkMs, motion)` while the static `AsyncImage` underneath ramps its alpha to `1f - videoAlpha` (preventing double-stacked semi-transparent seams along the bottom dissolve).
  * The video dissolves into `PlayerBackdrop` (`PlayerBackdrop.kt` L236) using Riff's exact 6-stop vertical `DstIn` gradient (`0.40f -> 1.0f`).

### 1.2 Layer 2 — Living Colour Backdrop (Universal Fallback & Offline Mode)
* **When active:** Enabled by default (**Settings → Look and feel → Living player background**, default `true`—makes zero network calls). Runs whenever **no animated video cover is currently visible** (`videoAlpha < 0.99f`)—covering the ~75% of songs without official motion art, offline playback, device-local audio files (`local:*`), and the brief moment before an animated video cover finishes loading.
* **Mutual exclusion rule:** As `videoAlpha` fades `0f -> 1f`, the Living Backdrop's motion amplitude scales by `(1f - videoAlpha)` and stops its frame clock completely once `videoAlpha >= 0.99f`, so Riff never runs two competing animations or wastes GPU while decoding video.
* **Riff vs. Riff+ split:**
  * **Both editions (`riff` and `plus`):** Smooth, 30 fps organic colour drift derived from the cover's own 4 quadrant tones in `PlayerBackdropImages`, keeping dark covers dark, monochrome covers monochrome, and preserving Riff's `deckScrim` / `panelScrim` white-text contrast guarantees.
  * **Riff+ only (`plus`):** Subtle **audio-reactive bass pulse** (`45–160 Hz` post-EQ PCM energy from `VisualizerTap`, zero microphone access) gently modulates drift speed and lobe warmth in time with the song's beat.

---

## 2. File Layout & Verified Live Anchors (5 December 2026)

`NowPlaying.kt` is currently **634 lines** (limit: **700 lines** enforced by `scripts/quality/static_checks.py`). All new logic lives in focused files under `com.musicglass.personal`:

| File | Source Set | Live Anchor / Est. Lines | Responsibility |
|---|---|---|---|
| `AnimatedArtworkModels.kt` *(new)* | `main` | ~150 | `AnimatedCover`, `AnimatedCoverSource`, title cleaning, Unicode NFD normalization, artist splitting, compilation/edition guards, candidate scoring. Pure JVM, zero Android imports. |
| `AnimatedArtworkProviders.kt` *(new)* | `main` | ~270 | `AnimatedArtworkTransport` seam, cookie-free `OkHttpClient`, `AppleMusicArtworkProvider` (anonymous JWT cache + backoff + catalog search/album lookup), `TidalArtworkProvider` (`X-Tidal-Token` search + UUID CDN expansion). |
| `AnimatedArtworkCache.kt` *(new)* | `main` | ~160 | `SimpleCache` (`cacheDir/animated-artwork-v1`, 150 MiB LRU + 2 GiB free-space floor), redirect-enforced CDN host allowlist, `CacheDataSource.Factory` over `OkHttpStreamDataSource`, TSV URL index (`animated-artwork-urls-v1.tsv`), `usedBytes()`, `clear()`. |
| `AnimatedArtworkRepository.kt` *(new)* | `main` | ~170 | Process-wide coordinator owned by `AppContainer`: 350 ms skip-settle debounce, `Mutex` serialization, 128-entry negative/positive LRU with provisional `album`-less miss upgrade, network/Data Saver gates. |
| `AnimatedArtworkPlayer.kt` *(new)* | `main` | ~320 | `HeroArtwork` composable (drop-in for `PlayerArtwork` in `NowPlaying.kt`), silent focus-free `ExoPlayer` (`maxVideoSize = 1280×1280`, `maxFrameRate = 30`), `TextureView` + API 31+ `RenderEffect` / API 30 `saveLayer` bottom fade, orphan `SurfaceTexture` teardown. |
| `LivingBackdrop.kt` *(new)* | `main` | ~230 | 4-quadrant colour extraction from `deckMesh`, API 33+ AGSL `RuntimeShader` + API 30–32 radial-Lissajous `ShaderBrush` fallback, 30 fps lifecycle/pause/power-saver clock. |
| `ArtworkPulse.kt` *(new)* | `plus` | ~100 | `BassPulseReader` (1st-order `140 Hz` low-pass RMS + rolling-peak EMA over `VisualizerTap`) and `rememberPlusArtworkPulse`. |
| `Visualizer.kt` *(edit)* | `plus` | L47–87 (225 lines) | Upgrade `VisualizerTap` from boolean `start()/stop()` to atomic reference-counted `acquire()/release()` so `VisualizerStrip` and `ArtworkPulse` never cancel each other. |
| `EditionFeatures.kt`, `plus/Edition.kt`, `riff/Edition.kt` *(edit)* | `main`, `plus`, `riff` | 156 / 116 / 52 lines | Add `@Composable fun rememberArtworkPulse(active: Boolean, remote: Boolean): () -> Float = { 0f }`. |
| `PlayerBackdrop.kt` *(edit)* | `main` | L144, L185, L236, L256–293 (293 lines) | Expose quadrant anchor colors on `PlayerBackdropImages` and invoke `drawLivingBackdrop(...)` between `images.mesh` and `images.blurred` while keeping `glass.layer.record(...)` intact. |
| `NowPlaying.kt` *(edit)* | `main` | L321, L379 (634 lines) | Hold `var videoCoverAlpha by remember { mutableFloatStateOf(0f) }`; pass `motionScale = { 1f - videoCoverAlpha }` + `playing` to `PlayerBackdrop`; replace `PlayerArtwork(...)` at L379 with `HeroArtwork(...)`. |
| `AccessibilitySettings.kt`, `SettingsSound.kt`, `LocalDataTransfer.kt` *(edit)* | `main` | L78–94 / L280–332 / L36–45 | Preference fields, `LookSection` toggles (below `BackgroundTile` L289), `living_backdrop` export/import spec. |
| `StorageScreen.kt`, `DiagnosticEvent.kt`, `AppContainer.kt`, `LocalDataController.kt`, `strings.xml`, `DesignTokens.kt` *(edit)* | `main` | L40–149 / L38–70 / L177–205 | Storage size measurement & **Animated covers** clear row (below L111), diagnostic event keys, container singleton, account-delete URL index clear, localized strings, tokens. |

---

## 3. Exact Component Specifications

### 3.1 Preferences, Export & Storage (`AccessibilitySettings.kt`, `SettingsSound.kt`, `StorageScreen.kt`)
1. **`AccessibilitySettings` (`prefs = "accessibility_display"`):**
   * `livingBackdrop`: key `"living_backdrop"`, default `true`, `updateLivingBackdrop(Boolean)`, included in `reload()` and `LocalDataTransfer.kt` `SETTINGS` (`SettingSpec("accessibility_display", "living_backdrop", acceptBool)`).
   * `animatedCovers`: key `"animated_covers"`, default `true` (owner, 5 Dec 2026), `updateAnimatedCovers(Boolean)`, included in `reload()`, **excluded** from `LocalDataTransfer.kt` `SETTINGS` so importing a backup never enables external third-party requests unprompted.
   * `animatedCoversWifiOnly`: key `"animated_covers_wifi_only"`, default `false` (owner, 5 Dec 2026), `updateAnimatedCoversWifiOnly(Boolean)`, included in `reload()`, **excluded** from `LocalDataTransfer.kt` `SETTINGS`.
2. **`LookSection` (`SettingsSound.kt`, immediately below `BackgroundTile(preferences)` at L289):**
   * `BentoTile` containing:
     * `SettingsToggleRow` (`tag = "settings_living_backdrop"`): **Living player background** — *"Gently moves the player's background colours while playing"*.
     * `SettingsDivider()`
     * `SettingsToggleRow` (`tag = "settings_animated_covers"`): **Animated covers** — *"Looks up looping album art from Apple Music and TIDAL"*.
     * Conditional when `preferences.animatedCovers` is `true`: `SettingsDivider()` + `SettingsToggleRow` (`tag = "settings_animated_covers_wifi"`): **Animated covers on Wi-Fi only** — *"Saves mobile data; covers already cached still play"*.
3. **`StorageScreen.kt` & Account Deletion:**
   * Add `animatedBytes: Long` to `StorageSizes` (`folderBytes(File(cache, ANIMATED_ARTWORK_DIR)) + File(cache, ANIMATED_ARTWORK_URLS_FILE).length()`) and subtract `animatedBytes` from `otherBytes` so `storage_other` stays accurate.
   * Add `StoreClear.AnimatedArtwork` row (`tag = "storage_clear_animated_artwork"`, right below `storage_clear_artwork` at L111) with confirmation dialog calling `AnimatedArtworkCache.clear(context)`.
   * Hook `AnimatedArtworkCache.clearUrls(context)` into **Delete local data for this account** (`LocalDataController`) so deleting account data leaves no cached `videoId -> url` rows behind.

### 3.2 Matching, Cleaning & Scoring (`AnimatedArtworkModels.kt`)
1. **Title cleaning (`cleanCatalogTitle`):** Strip video packaging noise case-insensitively (`(from|official|lyrical|lyric|music video|video|audio|visualizer|hd|4k...)`, `[...]`, trailing `|...`, standalone phrases). Retain trimmed original if blank.
2. **Normalization (`normalizeForArtworkMatch`):** NFD → strip combining diacritics → lowercase `Locale.ROOT` → replace `[^a-z0-9\s]` with space → collapse whitespace.
3. **Artist splitting (`splitArtworkArtists`):** Split on `,`, `&`, `×`, `x`, `feat.`, `ft.`, `featuring`, `with`, normalize each token, drop blanks.
4. **Hard gates:** Compilation/playlist rejection, all-wanted-artists exact match gate, variant (`live`, `acoustic`, `instrumental`, `karaoke`, `sped up`, `slowed`, `remix`) XOR mismatch rejection.
5. **Scoring (`scoreAppleCandidate`):** Base `10`, title exact `+15` / containment (`len >= 4`) `+7`, album exact `+20` / containment `+10` / mismatch `-5`, edition match `+4` / hit-only `-3`. Floor: `>= 22` with known album, `>= 25` without album.

### 3.3 Apple Music & TIDAL Providers (`AnimatedArtworkProviders.kt`)
* Cookie-free `OkHttpClient` (`CookieJar.NO_COOKIES`, 5s/8s/10s timeouts) with strict HTTPS & redirect host allowlist (`music.apple.com`, `amp-api.music.apple.com`, `*.mzstatic.com`, `*.apple.com`, `api.tidal.com`, `resources.tidal.com`, `*.tidal.com`; `127.0.0.1`/`localhost` allowed only in JVM tests).
* `AppleMusicArtworkProvider`: anonymous web JWT scrape with 30m backoff, 401 token rotation (bounded rejected set), 403/429 15m backoff, inline + bounded album `editorialVideo` lookup (`.m3u8`).
* `TidalArtworkProvider`: public `X-Tidal-Token` search, 401/403/429 15m backoff, strict UUID validation → `https://resources.tidal.com/videos/{path}/1280x1280.mp4`.

### 3.4 Disk Cache & Repository (`AnimatedArtworkCache.kt`, `AnimatedArtworkRepository.kt`)
* `SimpleCache` in `cacheDir/animated-artwork-v1` (150 MiB LRU + 2 GiB free-space floor), `animated-artwork-urls-v1.tsv` (max 512 rows, 14-day expiry).
* `AnimatedArtworkRepository`: 0 ms fast path for cached hits (works offline & metered if cached bytes exist), 350 ms skip-settle debounce (`RuntimeDependencies.wait`), `Mutex` serialization, 128-entry LRU with provisional album-less miss upgrade, Wi-Fi-only & Data Saver guards.

### 3.5 Silent Video Hero Player (`AnimatedArtworkPlayer.kt`)
* Focus-free silent `ExoPlayer` (`volume = 0f`, `handleAudioFocus = false`, `REPEAT_MODE_ONE`, `C.TRACK_TYPE_AUDIO` disabled, `maxVideoSize = 1280×1280`, `maxFrameRate = 30`).
* `TextureView` center-crop matrix, 6-stop `DstIn` bottom fade (API 31+ `RenderEffect`, API 30 `saveLayer`), static `PlayerArtwork` underneath until fresh `SurfaceTexture` frame latches, `videoCoverAlpha` muting `LivingBackdrop` to 0 fps, orphan `SurfaceTexture` teardown.

### 3.6 Living Colour Backdrop & Riff+ Bass Pulse (`LivingBackdrop.kt`, `PlayerBackdrop.kt`, `ArtworkPulse.kt`)
* 4 quadrant anchor tones from `deck` in `PlayerBackdrop.kt` (L185).
* API 33+ AGSL `RuntimeShader` + API 30–32 zero-allocation radial Lissajous fallback at 30 fps cap, drawn between `images.mesh` and `images.blurred` inside `glass.layer.record(...)` so `deckScrim`/`panelScrim` contrast and Kyant refraction stay intact.
* 0 fps when paused / reduced motion / power saver / queue open / dragging / `videoCoverAlpha >= 0.99f`.
* Riff+ `VisualizerTap.acquire()/release()` ref-counting + `ArtworkPulse.kt` 140 Hz low-pass bass RMS pulse (zero mic access).

---

## 4. Implementation & Verification Log

| Stage | Status | Notes / Verification |
|---|---|---|
| **Step 0 — Context & Plan Sync** | Done | Re-read all live post-0.46.0 anchors and copied plan to `docs/animated-artwork-plan.md` (`b5b2ff89`). |
| **Part A — Bug Fixes (1.1–4.2)** | Done | All 14 bug fixes implemented in isolated commits (`e2d95348`..`f57d8628`), verified with focused dual-edition tests and `static_checks.py` (0 findings). |
| **Stage 1 — Prefs, Toggles, Pulse Seam** | Done | `AccessibilitySettings.kt`, `LocalDataTransfer.kt`, `SettingsSound.kt`, `strings.xml`, ref-counted `VisualizerTap`, `ArtworkPulse.kt` (`PEAK_FLOOR = 0.08f`), `Edition.rememberArtworkPulse` (`d048b5ec`). Verified via `SettingsPagesTest`, `EditionAudioTest`, `ArtworkPulseTest` on `riff` & `plus`. |
| **Stage 2 — Living Backdrop** | Done | `LivingBackdrop.kt` (API 33+ AGSL `RuntimeShader` + API 30–32 zero-allocation radial Lissajous fallback), `PlayerBackdrop.kt` quadrant anchors, `NowPlaying.kt` wiring (`9fd63ff8`). Verified via `LivingBackdropTest` on `riff` & `plus`. |
| **Stage 3 — Models & Providers** | Done | `AnimatedArtworkModels.kt`, `AnimatedArtworkProviders.kt` (cookie-free HTTPS + redirect allowlist, Apple Music JWT rotation/backoff, TIDAL UUID expansion), `DiagnosticEvent.kt` host classes (`76718732`). Verified via `AnimatedArtworkModelsTest`, `AnimatedArtworkProvidersTest`, `DiagnosticEventTest` on `riff` & `plus`. |
| **Stage 4 — Disk Cache, Repo & Storage UI** | Done | `AnimatedArtworkCache.kt` (150 MiB `SimpleCache`, 2 GiB `FreeFloorDataSink`, TSV URL index), `AnimatedArtworkRepository.kt` (350 ms settle, provisional album-less miss upgrade, Data Saver & Wi-Fi-only gates, offline cached playback), `AppContainer.kt`, `StorageScreen.kt`, `LocalDataController.kt` (`97f0f0ed`). Verified via `AnimatedArtworkRepositoryTest`, `StorageScreenTest` on `riff` & `plus`. |
| **Stage 5 — Silent Hero Video Player & Wiring** | Done | `AnimatedArtworkPlayer.kt` (`HeroArtwork`, `FadingVideoFrame`, API 31+ `RenderEffect` / API 30 `saveLayer`, orphan `SurfaceTexture` teardown), `newAnimatedCoverPlayer` placed in `AnimatedArtworkCache.kt` to satisfy screen-file direction check, wired in `NowPlaying.kt` (`38eb44cc`). Verified via `AnimatedArtworkPlayerTest`, `LivingBackdropTest` on `riff` & `plus`. |
| **Stage 6 — Docs & Dual-Edition PR Verification** | Done (`06cf3db2`, `6052a7bd`) | Updated `docs/privacy.md`, `docs/features.md`, `docs/animated-artwork-plan.md`; verified zero new third-party dependencies and `static_checks.py`. Full `verify.py --lane pr` later passed (`PASS_LOCAL`) across all 9 gates on both editions at `6052a7bd` (`pr-20261205T205726Z`). |
| **Owner Refinements, Defaults & Daily Clear** | Done (`ca80c643`, `e54e27c5`, `f9c2e208`, `18a800fb`) | Improved Apple Music `editorialVideo` lookups & lower-deck Living Backdrop swirl (`ca80c643`, `e54e27c5`); added automatic daily 04:00 local-time animated cover cache clearing (`f9c2e208`). Per owner's 5 Dec decision (`18a800fb`), defaults were `animated_covers = true` (on), `living_backdrop = false` (off), and `animated_covers_wifi_only = false` (off). **Owner, 6 Dec 2026:** the Living player background defaults on again (`living_backdrop = true`), and its wash now cross-fades its palette and draws once per frame instead of once per cover (see the 6 Dec row below). |
| **Overnight 0.50.0 Full Verification** | Done (`6052a7bd`, emulator & upgrade) | Verified in standalone unit suites (`testRiffDebugUnitTest`, `testPlusDebugUnitTest`), `verify.py --lane pr`, API 31 & 36 emulator lanes, and `0.45.0 -> 0.50.0` in-place upgrade UI check confirming `Living player background` off, `Animated covers` on, and `Animated covers on Wi-Fi only` off. *(Note: Sections 1 & 3.1 above reflect the initial 4 Dec draft defaults; the 5 Dec default was later reversed on 6 Dec, see the row above.)* |
| **Living backdrop smoothness, default on, stats font** | Done (6 Dec 2026) | The living wash and legibility scrims are drawn once per frame (previously once per cover during the 1.2 s artwork cross-fade, which brightened the 92 % wash toward 99 % and darkened the deck scrims by up to 1.5×, then snapped back); the palette now eases between covers instead of switching, extracted colours are cached per artwork address, and the scrims use fixed brushes instead of new gradient shaders each frame. `living_backdrop` defaults on. The Plus player stats line uses the app's SF Pro family. |
