# Software Bill of Materials (SBOM) — Riff Desktop

## Release Metadata
- **Package Name**: Riff Desktop Preview
- **Version**: 0.1.0 desktop (generated runtime identity matches native package; Android version is separate)
- **Target OS**: Windows 11 x64 initially
- **Generated**: November 2026
- **Architecture**: Modular Compose Multiplatform JVM with isolated Audio Worker runtime

---

This is a manually maintained inventory, not a complete generated/audited SBOM. Runtime versions below were checked against the local packaged jars on 2 November 2026. Authentication/installation claims are limited as described below.

## Direct Dependencies and Component Inventory

| Component Name | Version | Supplier / Origin | License | Purpose | Pinned Hash / Evidence |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **OpenJDK JRE** | 21.0.12.1+1 | Eclipse Adoptium / Temurin | GPLv2 with Classpath Exception | Embedded runtime environment for packaged `.exe` and `.msi` | Verified toolchain JDK 21 |
| **Kotlin Compiler** | 2.4.10 | JetBrains | Apache-2.0 | Language compiler and runtime library | `gradle/verification-metadata.xml` |
| **Compose Multiplatform** | 1.12.2 | JetBrains | Apache-2.0 | Desktop UI toolkit and state management | JetBrains Compose Multiplatform plugin |
| **Skiko** | 0.150.2 | JetBrains / Google | BSD-3-Clause | Hardware-accelerated Skia rendering engine | Bundled with Compose Desktop runtime |
| **Kotlinx Coroutines** | 1.11.0 | JetBrains | Apache-2.0 | Asynchronous IO, clock flows, IPC streaming | `kotlinx-coroutines-core-jvm` |
| **Java Native Access (JNA)** | 5.19.1 | JNA Contributors | Apache-2.0 / LGPL-2.1 | Win32 interop (DwmSetWindowAttribute, SetThreadExecutionState) | `net.java.dev.jna:jna:5.19.1` |
| **Inter Variable Font** | Android-identical bundled binary | Rasmus Andersson | SIL Open Font License 1.1 | Optical typography and interface rendering | `app/src/main/res/font/inter_variable.ttf` (SHA-256 validated) |
| **Kyant Backdrop** | 2.0.1 | Kyant (`io.github.kyant0`) | Apache-2.0 | Compose Multiplatform liquid glass (R3.22 spike; the app keeps its own glass until the owner accepts the spike) | `gradle/verification-metadata.xml`; `licenses/KYANT-BACKDROP-APACHE-2.0.txt` |
| **Kyant Shapes** | 1.2.1 | Kyant (`io.github.kyant0`) | Apache-2.0 | Backdrop's companion shapes library, pulled in by it | `gradle/verification-metadata.xml`; `licenses/KYANT-BACKDROP-APACHE-2.0.txt` |

---

## Internal Modules and Engines

| Module / Component | Language | Scope | Functionality |
| :--- | :--- | :--- | :--- |
| **`:desktop:main`** | Kotlin 2.4.10 | Host UI | Glass layout, titlebar, navigation sidebar, stages, dock, inspectors |
| **`AudioWorkerMain`** | Kotlin 2.4.10 | Subprocess | Required packaged JVM worker; native FFmpeg/WASAPI JNI bridge, no production in-process fallback |
| **`DesktopDualDeckMixer`** | Kotlin 2.4.10 | Core Audio | Bounded Float32 stereo/48kHz dual-deck equal-power crossfade, desktop EQ/gain/limiter; Automix parity pending |
| **`DesktopAudioCache`** | Kotlin 2.4.10 | Cache | 256 MiB LRU audio disk cache with persistent manifest and SHA-256 keys |
| **`DesktopSessionRepository`** | Kotlin / SQLDelight | Storage | Actual SQLite WAL/FULL durable checkpoint and bounded receipts; full relational library migration pending |
| **`DesktopUpdateClient`**| Kotlin 2.4.10 | Security | Ed25519-authenticated metadata coordinator with durable freshness/compatibility; production defaults disabled |
| **`WindowsChrome`** | Kotlin / JNA | OS Window | Native Win32 `WM_NCHITTEST` borderless caption and resizing integration |
| **`WindowsSMTC`** | Kotlin 2.4.10 | OS Media | Adapter component only; actual WinRT SMTC media-flyout publication pending |
| **`WindowsTray`** | Kotlin / AWT | System Tray | Taskbar notification area icon with Explorer restart recovery |

---

## Cryptographic and Security Controls

- Ed25519 verifies exact domain/length-prefixed metadata payloads using explicitly configured local trust. No TEST-ONLY key is bundled as production trust.
- Strict schema parsing precedes target/signer/host checks and atomic scoped sequence/digest/version/time policy. SHA-256 identifies metadata; checksums alone do not authenticate a publisher.
- Runtime installed identity is generated from desktop package version 0.1.0. Missing deployment configuration disables checks; no Android-derived default remains.
- Revalidation rejects superseded/expired offers. Installation activation still needs serialization against later accepted metadata.
- No collector, artifact downloader/staging, Authenticode, installer execution or recovery acceptance is claimed. M6 is incomplete. See [UPDATE-05](handoffs/update-05-result.md).

## Phase 1 runtime additions

SQLDelight 2.1.0 / Xerial SQLite JDBC 3.51.3.0, Ktor 3.5.2 and InnerTubeX desktop 0.7.2 now belong to the real runtime graph (Ktor and InnerTubeX superseded on 6 November; see "Provider version" below). Native FFmpeg is `n8.1.3-32-g760d10603e-20261102`, with avformat62, avcodec62, avutil60 and swresample6, LGPL-3.0. Archive SHA-256/size pins are in `native/riff-audio/dependencies.json`; build and source details are in `native/riff-audio/README.md`. Zig 0.15.2 is build-only and not distributed. This inventory remains manually maintained and does not close the Phase 5 corresponding-source/transitive-license gate.


## Phase 2/3 additions

`:desktop-data` now owns real scoped relational SQLite/FTS, library scanning metadata, playlists, history, catalog, artwork and lyric document records; the old custom-file database remains test-only. ICU4J 78.3 supplies offline mechanical lyric transliteration, under Unicode License v3 plus retained upstream historical notices in `licenses/ICU4J-78.3-LICENSE.txt`. The approved codec vectors are test-only and unshipped, pinned by `native/riff-audio/codec-test-inputs.json`; the complete original HE-AAC v2 package is retained outside the distribution. These entries do not close the public-release transitive-source/license gate.


## SoundTouch Float32 tempo engine (3 November 2026)

SoundTouch 2.4.1, Olli Parviainen and contributors, LGPL-2.1-or-later, official source https://www.surina.net/soundtouch/soundtouch-2.4.1.tar.gz . SHA-256: e07abf20ce8f95850c280132e1f61ad400fc1f4011b7fac698a503de6aab6733 (607,365 bytes). Unmodified source archive: `native/riff-audio/vendor/soundtouch-2.4.1.tar.gz`; full license: `licenses/SOUNDTOUCH-LGPL-2.1.txt`. The bridge compiles the pinned Float32 source into riff_audio.dll; no extra platform DLL is introduced. Native source pins live in `native/riff-audio/dependencies.json`, not Maven verification metadata. The build rechecks the archive and extracts only regular required header/library-source entries. The unused Linux example symlink is never extracted. Source/license are copied into the distribution's native license directory. The archive contains no audio test media.

## Provider version (6 November 2026, desktop PLAN.md Task 1.7)

`:desktop:dependencyInsight` shows desktop resolving **InnerTubeX 0.11.2** (`innertubex-desktop-0.11.2.jar`), not 0.7.2. It moved on 5 November, when Android's playback commit `93814ac` raised the shared catalog entry `innertubex`; nothing on the desktop side noticed. The owner chose to keep 0.11.2. Desktop now has its own entry, `desktop-innertubex` in `gradle/libs.versions.toml`, and `:desktop:verifyProviderJvm` fails unless both the provider probe and `:desktop`'s `runtimeClasspath` resolve exactly the version that entry names.

The provider's runtime graph on 0.11.2 (`desktop/build/reports/provider-jvm.txt`) adds or changes:

| Component | Version | License (from its POM) | Note |
| :--- | :--- | :--- | :--- |
| InnerTubeX desktop | 0.11.2 | GPL-3.0 | Was 0.7.2. |
| QuackJS JVM | 0.1.2 | GPL-3.0-only | New with 0.11.2; replaces QuickJS. The jar holds no native library (no DLL). |
| Ktor client (core, CIO, websockets, SSE and the rest) | 3.6.0 | Apache-2.0 | Was 3.5.2; `:desktop` also declares 3.6.0 directly. |

Live provider evidence recorded before this date ran on 0.7.2 (every frozen soak runtime lists `innertubex-desktop-0.7.2`); see the capability matrix for what that leaves unproven on 0.11.2.

## Windows integration (8 November 2026)

`riff_windows.dll` is Riff source built with the existing Zig 0.15.2 C++ compiler and Microsoft
C++/WinRT 3.0.260818.1 (MIT). The NuGet archive is SHA-256 pinned in
`native/riff-windows/dependencies.json`; its generator has a verified Microsoft Authenticode signature.
The generator and NuGet package are build-only. Generated headers are derived from the installed
Windows metadata, whose hashes are recorded beside each native output. Windows API-set, USER32,
Kernel32, Advapi32 and COM libraries are operating-system components, not redistributed SDK DLLs.
`licenses/CPPWINRT-MIT.txt` accompanies the distribution. No MSVC runtime was added.
Discord presence was removed rather than shipping a placeholder client ID.

Phase 6 mood photographs: no new library dependency. Owner approved Openverse/Wikimedia lookup and returned licensed-image hosts on 8 November 2026. Pure selection/license policy is adapted from Android MoodPhotoPolicy.kt; image author, source page and license metadata stay with each cached photograph. The UI exposes attribution.

## About this song — R2.24 (12 November 2026)

No runtime library or artifact added. Existing JDK HTTP, Ktor URL and kotlinx JSON/coroutines support the isolated public-metadata client. Android feature 17 / D14 approves `musicbrainz.org` recording/work/artist lookups, `www.wikidata.org/w/api.php` sitelinks and language-only `<language>.wikipedia.org/api/rest_v1/page/summary/` paths. Trigger/fields: open Background (or Retry), title/primary artist, then returned entity IDs/article titles and preferred/English language. No account/session client or Genius. HTTPS exact destinations, no redirects, 512 KiB bodies, shared 1.1-second MusicBrainz gate and Retry-After cooldown. Excerpts are plain text with Wikipedia language/source links; facts retain MusicBrainz links. Local cache: thirty days, 200 answers, 64 KiB each, no failed answers or backup/export. See [privacy](../privacy.md#windows-about-this-song-12-november-2026).

## Lyric translations and source choice — R2.14 (12 November 2026)

No new library, artifact or background network host. Existing XML/JSON parsers, ICU romanization and the isolated lyric transport parse TTML translations/transliterations and NetEase tlyric. The 4-language/500-character bounds add no translation service. Explicit provider selection uses the existing eight adapters and their existing metadata fields, destination guards, timeouts/rate gates and credential-free transport. Explicit source-page clicks may open Android's existing provider pages (`betterlyrics.org`, `lrclib.net`, `lrc.red`, `music.163.com`, `music.youtube.com`, `lyrics.ovh`) in the system browser; local sidecar paths and other destinations are not offered. No app/account write route is added. Transient manual documents never replace the automatic SQLite cache or downloads. See [privacy](../privacy.md#windows-lyric-translations-and-source-choice-12-november-2026) and [implementation status](lyrics-translations-status.md).

## Search by lyrics — R2.16 (12 November 2026)

No new runtime artifact, library or network host. Android's matcher uses the JDK Normalizer and existing script detection. After the required memory baseline exceeded 10 ms, the existing SQLite driver's FTS5 narrows candidates using deduplicated, generated bigram/trigram terms; Android's matcher confirms every excerpt. The auxiliary table is initialized beside track_fts, without changing relational schema version 10. Lyrics mode has no provider, suggestion, history or credential route. See [privacy](../privacy.md#windows-search-by-lyrics-12-november-2026) and [status](lyrics-search-status.md).

## song.link sharing — R2.15 Part 1 (12 November 2026)

No new dependency or runtime network request. Android's SharedLinks songShareText formatter builds the address locally; the existing Compose clipboard port copies it on explicit action and reports success/failure. song.link is a recipient-opened landing page, not a desktop API host. Tests inject a fake clipboard and open no window. See [privacy](../privacy.md#windows-songlink-sharing-12-november-2026) and [status](sharing-replay-status.md).

## Most replayed — R2.15 Part 2 (12 November 2026)

Android's existing anonymous WEB-client POST to `www.youtube.com/youtubei/v1/next?prettyPrint=false` is approved under D14 for the same public video ID/client context and five-second current-song trigger. Desktop uses only the existing JDK HttpClient and JSON stack: no artifact, dependency download or account/provider-client reuse. A dedicated client has no cookie handler/authenticator, no redirects, exact destination checks and a streamed 4,000,000-byte limit. Finite, ordered, non-overlapping 2–1,000 buckets for the same video/type/duration are validated before selecting a peak after ten seconds. Cached peaks/misses are memory-only, 64 entries, ten-minute miss suppression. Main explicitly supplies this service; test/headless hosts default to none unless a fake is injected. See [privacy](../privacy.md#windows-most-replayed-lookup-12-november-2026) and [status](sharing-replay-status.md).

## R2.18 playlist import — 13 November 2026

No runtime artifact or network host added. Android PlaylistImport/PhonePlaylistsScreen readers and matcher use the existing Kotlin/coroutines/serialization stack; sequential matching uses the existing public YouTube Music song-search provider. SQLite schema 11 / migration `10.sqm` adds draft and copy receipts alongside existing scoped playlists. No Spotify SDK/authentication, remote-copy transport or native engine change. See [status](playlist-import-status.md) and [privacy](../privacy.md#windows-playlist-import-13-november-2026).

## Scrobbling — R2.17 (13 November 2026)

No new runtime artifact/library. Existing JDK HTTPS, coroutines, kotlinx JSON, SQLite and current-user DPAPI provide the implementation. D14 / Android feature 2 approves api.listenbrainz.org (token validation; single/import/playing_now), ws.audioscrobbler.com (signed Last.fm authorization/scrobble/now-playing) and www.last.fm (explicit system-browser authorization). Fields, opt-ins and triggers are described in [Windows scrobbling privacy](../privacy.md#windows-scrobbling-13-november-2026). Dedicated no-cookie/no-redirect transport accepts exact HTTPS API paths and bounds replies to 64,000 bytes. Both services are off until connected; Last.fm is hidden without riffLastfmKey and riffLastfmSecret. Those build credentials use a separate generated resource and are inherently extractable; user tokens are DPAPI sealed and excluded from diagnostic/portable export. No real account, API credential or live service request was used for verification.

## AutoEq headphone profiles — R2.19 (13 November 2026)

The single Android asset app/src/plus/assets/autoeq/profiles.tsv is copied into desktop resources as autoeq/profiles.tsv: 454,000 bytes, SHA-256 82dedbc015f9178e5e259aa07f83d73bb986f9b1138512baee71af9684e2b027. It contains 8,827 seven-band pre-fitted profiles from AutoEq snapshot 7ae0f56, with 23 measurers / 49 source-rig pairs and MIT notices retained inside the TSV. licenses/AUTOEQ-MIT.txt is included in META-INF/licenses; NOTICE credits all measurement sources. Owner's 8 November choice approved the complete snapshot under AutoEq's MIT notice, replacing the earlier proposed source restriction. No new runtime artifact, network host or on-demand download; imported profile text is fitted locally with existing EQ maths. Hearing/file-picker/screen acceptance stays held.

## Approved WebView2 integration — R2.3

Microsoft.Web.WebView2 1.0.3650.58: owner-approved SDK from api.nuget.org, pinned archive/header/x64 signed loader/license in native/riff-webview/dependencies.json. Exact archive SHA-256 911a472128c82ac8baa0c486c23342cc9dd6e7dc50d754e676726642ca065c60; shipped WebView2Loader.dll SHA-256 8427b1fc58ec707813e5c0a51eb5d69397bb333250a7b891be4d3b123f1e0f1c. Original Microsoft BSD-3-Clause text preserved in licenses/WEBVIEW2-BSD-3-CLAUSE.txt and packaged resources. CMS/content/timestamp and offline trust-chain verification recorded; no revocation query. Existing Zig/MinGW compiles riff_webview.dll; owner approved dynamic loader after static MSVC ABI mismatch. No new Gradle/JNA library, compiler or runtime installed. Evergreen Runtime is detected only and not bundled, installed or downloaded. Android-approved Google login families/country list and fields/trigger documented in privacy.md; no extra runtime network host. [Status](account-screen-status.md).

R2.4 reuses pinned InnerTubeX/Ktor/CIO and the existing music.youtube.com host for authenticated Home/filter browse and Podcast search with Android’s cookie/visitor/data-sync/index fields. No new artifact or host. Per-session clients, bounded scoped metadata caches and exception classification are documented in [signed-in feeds status](signed-in-feeds-status.md) and privacy.md; all HTTP/account tests use fakes.

R2.5 reuses existing InnerTubeX/Ktor/SQLite/SQLDelight. Music browse IDs match Android: FEmusic_liked_playlists, VLLM, FEmusic_liked_albums and FEmusic_library_corpus_track_artists, with existing session fields and continuation trigger. Schema 13/migration 12 stores derived account metadata only. No artifact/host added. [Account library source/validation](account-library-status.md).


R2.6 adds no artifact/library/host. The existing pinned InnerTubeX/Ktor/QuackJS extractor and FFmpeg remain in the separate worker, using a private protocol 2.17 session frame; Android WebView attestation equivalence is not claimed. See signed-in-streams-status.md.

## Account writes — R2.7

Reuses pinned InnerTubeX/Ktor/CIO, SQLite/SQLDelight and Compose. No host or artifact added. Android-approved Music WEB_REMIX like/unlike, playlist edit/private-create and next/browse read-back fields/triggers are documented in privacy.md. Schema 14/migration 13 adds cross-owner copy bookkeeping only; existing same-owner journals stay compatible. All account mutations are tested with fakes; real writes remain individually held. [Status](account-writes-status.md).


### R2.26 · Tagged M4A export

No new artifact, host, library or FFmpeg rebuild. Existing pinned LGPL FFmpeg 8.1 supplies mp4/ipod muxers and the native aac encoder; local -h capability receipts are in artifacts/desktop/r2-26-ffmpeg-capabilities.json. AAC is stream-copied; Opus/Vorbis use libavcodec AAC-LC at 256000 bit/s after consent, with the existing libswresample. The Kotlin tag writer is a watched in-repository Android port. Existing redistribution/source/license obligations (PLAN 11.3) remain unchanged. Only cached metadata/lyrics/cover are read for a user-chosen file; no feature network request or account write is added.


### R2.28 · ZXing QR core

Added the same Android JVM coordinate com.google.zxing:core:3.5.3, already present in the approved Gradle cache; SHA-256 8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82. Its strict pin already exists in gradle/verification-metadata.xml and was verified locally before the offline build. Apache License 2.0: licenses/ZXING-APACHE-2.0.txt, copied from the repository’s existing full Apache 2.0 text, packaged under META-INF/licenses, with attribution in NOTICE.md. No ZXing JavaSE, camera, platform decoder or other library is added. The core performs only local QR drawing/reading; label lookups reuse the existing Android-approved anonymous YouTube Music endpoints/fields after the image-read action. No new network host or account write.


### R2.25 · DJ key/tempo ordering

No artifact, model, library, network host or native rebuild added. Watched Android Plus arithmetic reuses desktop's existing FFT/light onset tracker and pinned local FFmpeg decoder. Separate version-1 bounded DJ TSV results do not replace the existing light/learned Automix envelope formats. Decode-only validation opens no endpoint; all window/account/listening holds remain. [Status](dj-order-status.md).


### R2.21 · Windows output observation

No new artifact, host, library, model or download. The existing pinned Zig/MinGW Windows SDK and ole32/uuid link set supply IMMNotificationClient, IAudioEndpointVolumeCallback and IAudioVolumeDuckNotification / IAudioSessionManager2. Protocol 2.18 carries bounded local state only. RegisterDuckNotification uses a null session ID for observer-only notifications, without changing Windows ducking ([Microsoft API reference](https://learn.microsoft.com/en-us/windows/win32/api/audiopolicy/nf-audiopolicy-iaudiosessionmanager2-registerducknotification)). The rebuilt native source/DLL hashes and decode-only/ABI receipts are in [output resume status](output-resume-status.md). All actual endpoint/mixer/listening/screen checks remain owner-held.


### R2.20 · Independent song pitch

Uses the existing vendored/pinned SoundTouch 2.4.1 LGPL processor and Windows FFmpeg build; no library, host, model, artifact or download added. Calls SoundTouch setTempo and setPitch independently; neutral bypass allocates no processor. Native codec validation uses file decoding and mathematical signals/memory output only. [Source, receipts and held listening](pitch-status.md).

## Sing model (R2.27, 14 November 2026)

Owner approved bundling Android's existing Deezer Spleeter 2-stems v1.4.0 model, converted to ONNX opset 13/fp32: app/src/plus/assets/sing/spleeter-2stems.onnx, **78,610,631 bytes**, SHA-256 **6fab07d704beb79a562f4f2244583400a688d34606e3108a8d6ff05a1640e4ce**. MIT, copyright 2019-present Deezer SA; licenses/SPLEETER-MIT.txt is copied into META-INF/licenses and NOTICE includes desktop. copyDesktopSingModel streams the checksum before copying into sing/spleeter-2stems.onnx resources. Runtime extraction is atomic and hash-verified before a mapped CPU session. Existing com.microsoft.onnxruntime:onnxruntime:1.31.1 is reused, with shared CPU options and telemetry disabled; no library or network host added. Conversion/provenance remains scripts/sing/README.md; no conversion/download was performed here.

Owner chose preparation ahead after the full instrumental benchmark. Local full instrumental and vocal measurements, packaged-resource size/hash/license audit and integrated host/worker tests are recorded in [Sing status](sing-status.md). No installer or listening acceptance is implied by the JAR resource audit.

## All-silence rules (R2.29, 14 November 2026)

In-repository Float32 adaptation of AndroidX Media3 1.11.1 SilenceSkippingAudioProcessor rules (Android Open Source Project, Apache 2.0). No Media3/Android/Guava runtime dependency or download added. NOTICE and packaged licenses/MEDIA3-APACHE-2.0.txt retain attribution and the full license. The test-only independent oracle reads existing Gradle-pinned cached AARs: media3-exoplayer SHA-256 588592baec110837c33ce0c82bb76464203e6b0621177bbe5d88779001a6f1ed; media3-common SHA-256 50813cf219c7c93ed8a32a750891ca6d1280729ecf7a90c49567adacd67ef31b. Extracted jars stay temporary; minimal isolated Util/Preconditions test plumbing never supplies silence decisions or enters the distribution. No C++/FFmpeg change, new host or library. [Evidence](all-silence-status.md).

## R2.30 · Acquired transition integration

No new artifact, library, host or model. Reuses existing FFmpeg, bundled Beat This!/ONNX Runtime and JNA's read-only Windows power-status query. Kotlin/data schema 15 and protocol 2.23 carry bounded optional track/live/video/source facts. The owner approved the two-line metadata-only native extension in [the decision record](transition-native-metadata-proposal.md). Rebuilt source SHA-256 79bdfe655d3e7c3182fe4eff4e47ccfffac0bf3bda81b70638482b69e73a9cf6; riff_audio.dll SHA-256 4bd091eef6f4a7b836a2ccfb80e8e10a7c2f403254c21d17daa791780a849c74. Existing pinned FFmpeg/SoundTouch/JNA artifacts are reused; no native mixer/decoder algorithm or artifact download changed. [Receipts/limits](transition-integration-status.md).

## Downloaded lyrics and cache lifecycle — R2.31 (15 November 2026)

No new artifact, native change, runtime library or network host. Existing SQLite, kotlinx JSON/coroutines and the approved eight lyric adapters implement schema 16. Android OfflineDownloadEngine's bounded lyric-asset request after an explicit public download (also resumed at desktop startup for missing assets) is the D14 trigger: public title/artist/album/duration or video ID, existing credential-free destinations/rate limits only. One lookup, at most 50 seconds, retains a verified audio lease and cannot fail the audio receipt. Private/live/episode rows are excluded. [Privacy and storage bounds](../privacy.md#windows-downloaded-lyrics-and-cache-lifecycle-15-november-2026), [source/test ledger](downloaded-lyrics-status.md). No dependency download or additional model.
