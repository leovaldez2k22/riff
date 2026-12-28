# Software Bill of Materials (SBOM) — Riff Desktop

## Release Metadata
- **Package Name**: Riff (D11; installed as `Riff.exe`, Start menu group "Riff", per-user)
- **Version**: 0.51.0 (the generated runtime identity matches the native package)
- **Target OS**: Windows 10 (22H2, build 19045) or 11, x64 (owner, 25 November 2026)
- **Generated**: November 2026
- **Architecture**: Modular Compose Multiplatform JVM with isolated Audio Worker runtime

---

The jar table was checked against `:desktop:createDistributable` on 23 November 2026 (night): 89 jars, all other hashes unchanged; the desktop, desktop-data and Skiko runtime jars are rebuilt by packaging, so their names and hashes change with each build. This is a manually maintained inventory, not a complete generated/audited SBOM. Runtime versions below were checked against the local packaged jars on 2 November 2026. Authentication/installation claims are limited as described below.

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
| **Satoshi Variable Font** | Fontshare download, 21 November 2026 | Indian Type Foundry | ITF Free Font License 2.0 (embedding allowed, no redistribution or modification) | Interface typography (owner, 21 November 2026) | `local-fonts/Satoshi-Variable.ttf`, git-ignored; SHA-256 `02ad131926aa46d282b6af73ad2bcaecb0ec6ef3b830a2f08dcabef44f1140ff` |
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
- Runtime installed identity is generated from desktop package version 0.40.0. Missing deployment configuration disables checks; no Android-derived default remains.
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

From 0.51.0 (owner, 27 December 2026) the model is no longer in the installer. Riff fetches the same file, with the same SHA-256, from this repository's `models-1` release on first use. The licence text stays in the app.

Owner approved bundling Android's existing Deezer Spleeter 2-stems v1.4.0 model, converted to ONNX opset 13/fp32: app/src/plus/assets/sing/spleeter-2stems.onnx, **78,610,631 bytes**, SHA-256 **6fab07d704beb79a562f4f2244583400a688d34606e3108a8d6ff05a1640e4ce**. MIT, copyright 2019-present Deezer SA; licenses/SPLEETER-MIT.txt is copied into META-INF/licenses and NOTICE includes desktop. copyDesktopSingModel streams the checksum before copying into sing/spleeter-2stems.onnx resources. Runtime extraction is atomic and hash-verified before a mapped CPU session. Existing com.microsoft.onnxruntime:onnxruntime:1.31.1 is reused, with shared CPU options and telemetry disabled; no library or network host added. Conversion/provenance remains scripts/sing/README.md; no conversion/download was performed here.

Owner chose preparation ahead after the full instrumental benchmark. Local full instrumental and vocal measurements, packaged-resource size/hash/license audit and integrated host/worker tests are recorded in [Sing status](sing-status.md). No installer or listening acceptance is implied by the JAR resource audit.

## All-silence rules (R2.29, 14 November 2026)

In-repository Float32 adaptation of AndroidX Media3 1.11.1 SilenceSkippingAudioProcessor rules (Android Open Source Project, Apache 2.0). No Media3/Android/Guava runtime dependency or download added. NOTICE and packaged licenses/MEDIA3-APACHE-2.0.txt retain attribution and the full license. The test-only independent oracle reads existing Gradle-pinned cached AARs: media3-exoplayer SHA-256 588592baec110837c33ce0c82bb76464203e6b0621177bbe5d88779001a6f1ed; media3-common SHA-256 50813cf219c7c93ed8a32a750891ca6d1280729ecf7a90c49567adacd67ef31b. Extracted jars stay temporary; minimal isolated Util/Preconditions test plumbing never supplies silence decisions or enters the distribution. No C++/FFmpeg change, new host or library. [Evidence](all-silence-status.md).

## R2.30 · Acquired transition integration

No new artifact, library, host or model. Reuses existing FFmpeg, bundled Beat This!/ONNX Runtime and JNA's read-only Windows power-status query. Kotlin/data schema 15 and protocol 2.23 carry bounded optional track/live/video/source facts. The owner approved the two-line metadata-only native extension in [the decision record](transition-native-metadata-proposal.md). Rebuilt source SHA-256 79bdfe655d3e7c3182fe4eff4e47ccfffac0bf3bda81b70638482b69e73a9cf6; riff_audio.dll SHA-256 4bd091eef6f4a7b836a2ccfb80e8e10a7c2f403254c21d17daa791780a849c74. Existing pinned FFmpeg/SoundTouch/JNA artifacts are reused; no native mixer/decoder algorithm or artifact download changed. [Receipts/limits](transition-integration-status.md).

## Downloaded lyrics and cache lifecycle — R2.31 (15 November 2026)

No new artifact, native change, runtime library or network host. Existing SQLite, kotlinx JSON/coroutines and the approved eight lyric adapters implement schema 16. Android OfflineDownloadEngine's bounded lyric-asset request after an explicit public download (also resumed at desktop startup for missing assets) is the D14 trigger: public title/artist/album/duration or video ID, existing credential-free destinations/rate limits only. One lookup, at most 50 seconds, retains a verified audio lease and cannot fail the audio receipt. Private/live/episode rows are excluded. [Privacy and storage bounds](../privacy.md#windows-downloaded-lyrics-and-cache-lifecycle-15-november-2026), [source/test ledger](downloaded-lyrics-status.md). No dependency download or additional model.

## Packaged runtime inventory (generated)

Task 11.3, 20 November 2026: written from `artifacts/desktop/phase1/package-audit.json`, which
`scripts/desktop/audit-phase1-package.py` produces from the packaged image. It lists every native library and jar
the image runs, with its SHA-256. The audit also checks each native library's imports: every one is a DLL shipped
beside it or part of Windows itself, 10 (22H2) and 11 alike (Win32 or the Universal C Runtime API sets), so no compiler runtime or
developer tool is needed on the user's machine. Run the script after any dependency change and paste its output here.

Worker protocol: `riff-audio/2.25`.

**Release image, 28 November 2026:** regenerated from the 0.40.0 release image built at 3795d170 on `phone-0.40.0-rc2` (audit PASS: 8 native libraries, 90 jars). Only the rebuilt project DLLs (`riff_audio`, `riff_webview`, `riff_windows`, same sizes), the `desktop` jar and the Skiko runtime jar changed; every other hash matched. Before that: Regenerated night of 27–28 November 2026 from the image built at `e9691834` (audit PASS: 8 native libraries, 90 jars). Changes since 25 November: `riff_windows.dll` (Shuffle/Repeat in the media overlay, 79c69fa8), the project's own `riff-sync` jar now listed, and rebuilt project jars and Skiko runtime. `riff_audio.dll` has a new SHA-256 at the same size although `native/riff-audio` is unchanged since 14 November (ca9c78c4): the native build is not byte-reproducible, so its hash changes on every rebuild. The release build's own hash is the one to record.

### Native libraries

| Library | Bytes | SHA-256 | Imports outside the image |
| :--- | ---: | :--- | :--- |
| `avcodec-62.dll` | 91,620,864 | `b8940df8ea0b5caebe1e3215c5c4a4aaa9cb77aa396cc16f247a81d77a720915` | ADVAPI32.dll, DNSAPI.dll, DWrite.dll, GDI32.dll, IPHLPAPI.DLL, KERNEL32.dll, MSIMG32.dll, RPCRT4.dll, SHELL32.dll, SHLWAPI.dll, USER32.dll, USERENV.dll, USP10.dll, WS2_32.dll, api-ms-win-core-synch-l1-2-0.dll, api-ms-win-crt-conio-l1-1-0.dll, api-ms-win-crt-convert-l1-1-0.dll, api-ms-win-crt-environment-l1-1-0.dll, api-ms-win-crt-filesystem-l1-1-0.dll, api-ms-win-crt-heap-l1-1-0.dll, api-ms-win-crt-locale-l1-1-0.dll, api-ms-win-crt-math-l1-1-0.dll, api-ms-win-crt-multibyte-l1-1-0.dll, api-ms-win-crt-private-l1-1-0.dll, api-ms-win-crt-process-l1-1-0.dll, api-ms-win-crt-runtime-l1-1-0.dll, api-ms-win-crt-stdio-l1-1-0.dll, api-ms-win-crt-string-l1-1-0.dll, api-ms-win-crt-time-l1-1-0.dll, api-ms-win-crt-utility-l1-1-0.dll, avutil-60.dll, bcrypt.dll, bcryptprimitives.dll, d2d1.dll, kernel32.dll, kernel32.dll, ntdll.dll, ntdll.dll, ole32.dll, swresample-6.dll, ws2_32.dll |
| `avformat-62.dll` | 19,846,144 | `f29ac8722893e33733800a7238ab831dfb0e6b3a7c46f652d8f23c17b177a5fd` | ADVAPI32.dll, CRYPT32.dll, GDI32.dll, IPHLPAPI.DLL, KERNEL32.dll, RPCRT4.dll, SHELL32.dll, Secur32.dll, USER32.dll, USP10.dll, WS2_32.dll, api-ms-win-crt-convert-l1-1-0.dll, api-ms-win-crt-environment-l1-1-0.dll, api-ms-win-crt-filesystem-l1-1-0.dll, api-ms-win-crt-heap-l1-1-0.dll, api-ms-win-crt-locale-l1-1-0.dll, api-ms-win-crt-math-l1-1-0.dll, api-ms-win-crt-private-l1-1-0.dll, api-ms-win-crt-runtime-l1-1-0.dll, api-ms-win-crt-stdio-l1-1-0.dll, api-ms-win-crt-string-l1-1-0.dll, api-ms-win-crt-time-l1-1-0.dll, api-ms-win-crt-utility-l1-1-0.dll, avcodec-62.dll, avutil-60.dll, bcrypt.dll, kernel32.dll, ncrypt.dll |
| `avutil-60.dll` | 3,021,824 | `644fe99cf20b8e9f5acb8c64fae1357e3d7295cb542ed9129cb4b73c67da6d88` | ADVAPI32.dll, CFGMGR32.dll, KERNEL32.dll, USER32.dll, api-ms-win-crt-convert-l1-1-0.dll, api-ms-win-crt-environment-l1-1-0.dll, api-ms-win-crt-filesystem-l1-1-0.dll, api-ms-win-crt-heap-l1-1-0.dll, api-ms-win-crt-locale-l1-1-0.dll, api-ms-win-crt-math-l1-1-0.dll, api-ms-win-crt-private-l1-1-0.dll, api-ms-win-crt-runtime-l1-1-0.dll, api-ms-win-crt-stdio-l1-1-0.dll, api-ms-win-crt-string-l1-1-0.dll, api-ms-win-crt-time-l1-1-0.dll, api-ms-win-crt-utility-l1-1-0.dll, bcrypt.dll, ole32.dll |
| `riff_audio.dll` | 998,912 | `5d577197dcb2e43aae11f34c52bdf7738544908cee6be8db5efeb6d6c6098e20` | AVRT.dll, KERNEL32.dll, api-ms-win-crt-convert-l1-1-0.dll, api-ms-win-crt-heap-l1-1-0.dll, api-ms-win-crt-locale-l1-1-0.dll, api-ms-win-crt-multibyte-l1-1-0.dll, api-ms-win-crt-private-l1-1-0.dll, api-ms-win-crt-runtime-l1-1-0.dll, api-ms-win-crt-stdio-l1-1-0.dll, api-ms-win-crt-string-l1-1-0.dll, api-ms-win-crt-time-l1-1-0.dll, avcodec-62.dll, avformat-62.dll, avutil-60.dll, ole32.dll, swresample-6.dll |
| `riff_webview.dll` | 470,016 | `3f3ea7deb23cb5c8ae50c84f6ae90ed920bf9718930e053b60a4dd40869eca61` | KERNEL32.dll, USER32.dll, api-ms-win-crt-convert-l1-1-0.dll, api-ms-win-crt-heap-l1-1-0.dll, api-ms-win-crt-locale-l1-1-0.dll, api-ms-win-crt-private-l1-1-0.dll, api-ms-win-crt-runtime-l1-1-0.dll, api-ms-win-crt-stdio-l1-1-0.dll, api-ms-win-crt-string-l1-1-0.dll, ole32.dll |
| `riff_windows.dll` | 477,184 | `70ce1714e91be4323752592d91b10769777c0eb3cc6e432ccf531936d65a0699` | ADVAPI32.dll, DNSAPI.dll, KERNEL32.dll, OLEAUT32.dll, USER32.dll, api-ms-win-core-winrt-error-l1-1-1.dll, api-ms-win-core-winrt-l1-1-0.dll, api-ms-win-crt-convert-l1-1-0.dll, api-ms-win-crt-heap-l1-1-0.dll, api-ms-win-crt-locale-l1-1-0.dll, api-ms-win-crt-private-l1-1-0.dll, api-ms-win-crt-runtime-l1-1-0.dll, api-ms-win-crt-stdio-l1-1-0.dll, api-ms-win-crt-string-l1-1-0.dll, ole32.dll |
| `swresample-6.dll` | 747,008 | `74fa22fab778ff242d01b8b581e594533ccf1a97475211f247baaca5e4b6ba24` | KERNEL32.dll, api-ms-win-crt-convert-l1-1-0.dll, api-ms-win-crt-environment-l1-1-0.dll, api-ms-win-crt-filesystem-l1-1-0.dll, api-ms-win-crt-heap-l1-1-0.dll, api-ms-win-crt-locale-l1-1-0.dll, api-ms-win-crt-math-l1-1-0.dll, api-ms-win-crt-private-l1-1-0.dll, api-ms-win-crt-runtime-l1-1-0.dll, api-ms-win-crt-stdio-l1-1-0.dll, api-ms-win-crt-string-l1-1-0.dll, api-ms-win-crt-time-l1-1-0.dll, api-ms-win-crt-utility-l1-1-0.dll, avutil-60.dll |
| `WebView2Loader.dll` | 160,320 | `8427b1fc58ec707813e5c0a51eb5d69397bb333250a7b891be4d3b123f1e0f1c` | KERNEL32.dll |

### Jars

| Jar | SHA-256 |
| :--- | :--- |
| `animation-core-desktop-1.12.2-e9420621a5a999d679c6cbd2f1a42.jar` | `d988b6b7d867146825a9da38e1522fc50580aa14986ab22a8b724fcdcef17875` |
| `animation-desktop-1.12.2-fdae3e449cd09fba75baf68dd23ffc.jar` | `755ca81764d5aae7afb2d5f72e3253a44a1cc9c0f890d1dcc319f0eb8f00736b` |
| `annotation-jvm-1.9.1-1d6a04b3b9847638d0529df8ef76a.jar` | `1e343917ebf27ba96fe4dc52b1cad7fd32b738fbc6355bb6cd5b3b305d7212d0` |
| `annotations-26.1.0-29c6b7959db13e3ac5ef35cf815368e.jar` | `ebc7aec252ed0c7d2d04c039d7f00e69f7b86b1f493c741d67b3ef31b986b054` |
| `atomicfu-jvm-0.28.0-70921245a0aed3c3e3d17c34ca3dbd87.jar` | `39576ec46b83412ff7a2909d24cccbba90400e91f9aa67b250309bc0872ecf52` |
| `backdrop-desktop-2bf54dbe1adf41c28e4a77ac1f1174c.jar` | `54722564bdf58ecf8e2c853e2a7ffd9673fae273fc7d62c6e5d1700087676bda` |
| `collection-jvm-1.5.0-4421442c114a4f8c8fe587cf2d668237.jar` | `70b35924e4babcdffa37d0e575ee039c56a2d97123342624c48b603233704341` |
| `core-3.5.3-b5269d7bf1eea1d06424c342829b117.jar` | `8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82` |
| `core-common-2.2.0-2212d240dfe1e8a7598ee117ccc316d.jar` | `65308a06b1c00ee186cb9e19321383f043b993813f1522c47f4a3e3303bdba41` |
| `desktop-4a20aa4af262d7a2ee7027c51534aea3.jar` | `51a1d40710bb7c0db7f8e28a0807639f9b2da0f31dc7565ffd3ad1c879af9eba` |
| `desktop-data-77d8524e757727bc5d9e892db77c8c9.jar` | `ed1e46b4ca807f746fd17219656fc9038fb34d75c54f2063342cb3d659391278` |
| `desktop-jvm-1.12.2-4ae609894295d208af37cd66a73dcb.jar` | `adaea6ec630420712dcfd52a356b46aef603129ca7f76cba204569112fa80e1c` |
| `foundation-desktop-1.12.2-af970f7348edc832f57bd29a9aceaf.jar` | `e1dc29cd9de2f1628a741866a112eedc62fec43bc548d0e4f434bf31207fd1e3` |
| `foundation-layout-desktop-1.12.2-a74242b69b6ea3e0269ad27af719fbe5.jar` | `57b54c104bae9eea0e90bb26487f8b64ead09a473f1b32cbed8579084f485e7b` |
| `icu4j-78.3-4f5918dcfd3b739b755e8408be926a2.jar` | `e962c1758d9659ea1e1fbab99c58683f654d304e1126ace19aaabfe39e0edb25` |
| `innertubex-desktop-0.11.2-beaf1388e047c36e95bc37bc66b59490.jar` | `ca8f82ba87ca71b1674f4b2517b6559dea94ddb549532199cb2a2a461eb6b3c8` |
| `jbr-api-1.9.0-4ae6ce27bcafb233efdbf54395d03.jar` | `7e37284e33b5b304ee6174dcaa92db949b257cc4c8991ca865e7daf5113d8279` |
| `jdbc-driver-2.1.0-734a6d743f73d4abfa230577ddc37bd.jar` | `a8bb05f2af956bc4100e3c2e1fbe948a6378bb7d4e21110d15159bf64aaac1d1` |
| `jna-5.19.1-cf327da3e9cf5a5d77c8a4354032929.jar` | `4fb141dd8ef6b0585ffceea4bc49602fbc6312fa977e2c488794ea3e6aafecae` |
| `jspecify-1.0.0-9133aba420d0ca3b01dbb6ae9992cf6.jar` | `1fad6e6be7557781e4d33729d49ae1cdc8fdda6fe477bb0cc68ce351eafdfbab` |
| `kaml-jvm-0.79.0-1b7ec488b727738e65a6aece765397.jar` | `2617129ac934b8c5152e6fc616222428809ede444fe7fa83231917bea141ea7f` |
| `kotlin-stdlib-2.4.21-16295f9a23d9d5828a2ac2385e0ded0.jar` | `bd8250210584cb659847dce9cda660f8e9906e5def7fbebcea93dc6dcb6a88a3` |
| `kotlinx-coroutines-core-jvm-1.11.0-41a5e9a2f2c9affb9d9ab254be5a984f.jar` | `d1d75aa01dffbb4d1c520e67e4c4e7f5f6174718e7cb4632412503f2f0e604fa` |
| `kotlinx-coroutines-slf4j-1.11.0-aa9f8a4e70944e6a49f380574b7648a.jar` | `1043471e7d5f99680df3a056cf766276e0fe339e48030dea503fc1c94c33743e` |
| `kotlinx-datetime-jvm-0.8.0-0.6.x-compat-21d7749d22d9cee0fd1846566883ae.jar` | `c764cb4882bb30a5b4279e07324ef60ed4f82f23a7bb420ee62550266d0f6162` |
| `kotlinx-io-bytestring-jvm-0.9.1-1fa18e5bc2d9838cb1e3967a5455d62.jar` | `8589de0b7c476bfdd02a24641685f609ade72f5e595cf2909c168acdba7e6ba4` |
| `kotlinx-io-core-jvm-0.9.1-e6e3ee3c3352736bc91761df2e51d056.jar` | `765d8851d8ca694706931331b92386844800867e041b720f1f193dbda874d370` |
| `kotlinx-serialization-core-jvm-1.12.0-24e3e2f5e3f1a7742da8f795f4a716.jar` | `bcfddcac76159058ba0953af05938c17111d238cd41be7191874656454d62f1a` |
| `kotlinx-serialization-json-io-jvm-1.12.0-b441ab29fd57544389812627d3c148f1.jar` | `01f605b17126f4e4f97f94234cd7c6bf6833bd1982ca120218d718678d1c62b4` |
| `kotlinx-serialization-json-jvm-1.12.0-85a487a7a38936b5bac42142a228cd.jar` | `879eb73e46cb63253ab0fa7cca4448f5c96bca1a16ff377abcb71ebab60e0631` |
| `ktor-client-cio-jvm-3.6.0-d647389774e9b3fab74f7e3dc841ca.jar` | `a12b3d94e140cc235a9b77f37f6946deee5e4d32cb8afa7b64b29746412c1dd0` |
| `ktor-client-content-negotiation-jvm-3.6.0-90a48be486c9b5a406285196d3e362d.jar` | `3498b42539eba4088360d9be2bec1bdcec0a86b066428b1d9efba53e9378a622` |
| `ktor-client-core-jvm-3.6.0-24a8158e3fc211dd7b2a3436c486c61.jar` | `7dc9a3c76bf43f672e8331aad1ecb06864f69f464ab1517c24ed8a38c86f812f` |
| `ktor-events-jvm-3.6.0-89513010a93344aa7fff795c4c32dcba.jar` | `d3962f4a4244102d1ef8b84b21429ffc26be3512b5f1f96c607265ca1cec5c0b` |
| `ktor-http-cio-jvm-3.6.0-1b27e6c6c7f4456c6148ac46147e.jar` | `4cabe83cb367e0a807f849f2d4313b9de563cffcec0d262844a783d51a47738d` |
| `ktor-http-jvm-3.6.0-50399141fb7257190cdf458ac58d33.jar` | `2a14cb160436b134c10793727aeed3055ae7014ff170c79ffbcd90b26dd90de2` |
| `ktor-io-jvm-3.6.0-34547b24e9639770fa42996bbd9f15bc.jar` | `7426ad1759833460507ee7065f17085410dc7b32081a1daee8c91cf6f40e257c` |
| `ktor-network-jvm-3.6.0-aa4d913a795dc83d662cf4c73d72a32.jar` | `746a751146d61865f51d6dd56b18e3e0fa68b36587561ee123ff7ce730d8c590` |
| `ktor-network-tls-jvm-3.6.0-46dd4f19bbca88be47fcf6d3f894da6.jar` | `09ed94b6783aacd3bb7d19ce606230153762bf68d399cbff0474299a00407a41` |
| `ktor-openapi-schema-jvm-3.6.0-47334e24475b3af9aedc237443d9fa.jar` | `b5a290b3e9ceb9a1b485bcb4813d1dacec28f7e88353f317080b9dddb2a9c9d1` |
| `ktor-serialization-jvm-3.6.0-41244b74425e4c8ce1d4145ef92c70.jar` | `d67f46cf64f8c97a2e14d4d5c0c1a4be315c8bc128bcc58370c0716363c258db` |
| `ktor-serialization-kotlinx-json-jvm-3.6.0-45f85c179d24df7a327b37c9fe6ef251.jar` | `d93f7e1bf838dba0d5b2a1553f0e0b3579f9e28fa6f98c4a3340307699c3d96f` |
| `ktor-serialization-kotlinx-jvm-3.6.0-4284d18f891311f548b4db5c2065af67.jar` | `bb5ca77c4a22ef9c606a4412e1d813a754c398b7bdbd543c5b9441f16e6bcdd7` |
| `ktor-sse-jvm-3.6.0-1664437222efa75f2a793e313b17d3fe.jar` | `9fcb5074b74d14b9f18ace4ee9acd6263176ae01b4e8e5c8f72b6aa978c279ea` |
| `ktor-utils-jvm-3.6.0-ae7eafc0871d5acdfbdfe2a87db6f3ec.jar` | `05698e23c0539c7042676a98557e3358e77e19efa9fa4fc2145f20ad8721aefc` |
| `ktor-websocket-serialization-jvm-3.6.0-74da9531dab1d2b7ecd7da1f18665a.jar` | `c87fe370c17868dc8c101947452bf8a8622363cf4d83a342334666bb46fe627b` |
| `ktor-websockets-jvm-3.6.0-099d5f1b5528b39207cada41c5f78f1.jar` | `3ef8b5d544dc7f9bd041a245bb8c2ff6647d0fd1e111a65b7be54977476a5464` |
| `lifecycle-common-jvm-2.11.0-14b667ae927764855aedc4f3c099.jar` | `e6a66e67b9f63a0fb6344f165c1d872376e5fe6d235bffb138af45122cf452a9` |
| `lifecycle-runtime-compose-desktop-2.11.0-b176c793de60d9c31bc2ae3987f7d29e.jar` | `d5336753ea4d5881ccfb8b0613e034eb241f0d8b4349536df1cd0ec86cf63664` |
| `lifecycle-runtime-compose-desktop-2.9.6-497e8fcabac8a5f5ee68cb2a1c8e70a4.jar` | `31c3c4b6dea38f078c46829dee2c43abba2bf8757b7ee8a0f660f31217364898` |
| `lifecycle-runtime-desktop-2.11.0-f14af19f336c43981285f2b83ea88f.jar` | `09f75a4a8d763cee5d6af36f422139a0205d3f6df2e2c5288cae42836f0b36ea` |
| `lifecycle-viewmodel-compose-desktop-2.11.0-9b8cf0a583b9f95d6c80da92f398b5.jar` | `1b4c58125c7b3693444f40c8ab76881d17fa74726860c24872a3dec3e0fad34b` |
| `lifecycle-viewmodel-desktop-2.11.0-f82f9216259467601fb180d915a6b118.jar` | `175c349266ccbb6a2036615725b7066ee3f3319665c98af42206ab3a582a43c3` |
| `lifecycle-viewmodel-savedstate-desktop-2.11.0-32f127f2f7fce65ea95a871fd81b1a2.jar` | `ca21720ce7f370cb21cabb5329b959eda624107ec06282e3bdc92582917b1d27` |
| `material-desktop-1.12.2-921af98aef5117e3c225b2aa7fe7b5d9.jar` | `0c1dd397b45a7cd830234ddf30d253b586259e726a5cd816cca2e79119a47fa2` |
| `material-ripple-desktop-1.12.2-14de3de9fc704811971ae5fc7fe212a.jar` | `06ac72a5f57b2e724ea129efbc71973a27a9e1ceeb7f568281dcb0d1ef4448fd` |
| `navigationevent-compose-desktop-1.1.0-6370d5c46488f619be7b5e63333545d2.jar` | `0514f5d5c14de3b422c48a4eaf1d9dd2ce265041339e4c51ce30db8da1690874` |
| `navigationevent-compose-desktop-1.1.1-7c81c6a8aa54e8beed4bae895cb91.jar` | `1d7d20d7826a2cc63ace9862cddd8a7085a11a3ea2cff258c28b3d58e57f143b` |
| `navigationevent-desktop-1.1.1-5d6b5b7abab9bd6abdc6485ffd91541.jar` | `4c92508d4bd3b9cafb2785e8211057d39ed8465b529660223864a19625cedb5b` |
| `okio-jvm-3.12.0-f2a95c6ea7856a419bd3a3165cac2.jar` | `b5f5f280bb628e9f58f8bd39e7bcd2b0919dc66d90f05b80d3aab22f1b99cbea` |
| `onnxruntime-1.31.1-feabdf299eb3f6197ee849a2712cbb2.jar` | `854b4fae9b5202371eb8cd978d2e872eafb75664ef2db2f3c91f2b095b518b62` |
| `quackjs-jvm-0.1.2-48e0f18bacce474b166949a8d476b.jar` | `2cbd422c8290e3eb497cbefaa5a7021f094e16e8b6d9d6de010a17e9b15603a4` |
| `riff-sync-97618739b0fedb6a54f23332cb67695f.jar` | `22cc926a88bc16f092bc6101c5093c218c38721d682f355f357d4c7bcf9c6c61` |
| `runtime-annotation-jvm-1.12.1-4190aa9d3047cacca43687b075ca9f41.jar` | `e291a6ae01ab71a7f48a568ec9744c6bf9b3f46ef72fbcdeb28c3407ae531c5e` |
| `runtime-desktop-1.12.1-1f10feae5687d5ddef2226983a95b8e.jar` | `ed390d7bf7bdba951359d127f4c1ddd223f535f5a6a63078c5c5ac6b6924eb08` |
| `runtime-desktop-1.12.2-b7d07b28974ce573c251fcf21c78ac5.jar` | `9a40fb9ac9b98a1b2d8be51ce57dbcf733e768fa06a9e4859a1775cb52bf6806` |
| `runtime-jvm-2.1.0-5bac733b6b1e11f882d362f1f1a6948.jar` | `948a99350cbad763577469dbc7bf53fc58d8a2576b75f480f2830da49b0098ae` |
| `runtime-retain-desktop-1.12.1-1a6731c44f232c5d9e1fb10edac28de.jar` | `9b7e62a7df333c33eff9e1a6d6c2508a4d8fe4b7a43778075538fe3da4bc4485` |
| `runtime-saveable-desktop-1.12.1-20894c61e27fb5db944c2ca8876eb2.jar` | `069949667409ab6de21053f9fdbff0869ae2a1f70a7212cdb89e7d409fd2552c` |
| `runtime-saveable-desktop-1.12.2-b997262ae4482c23c7c8a0c47e846924.jar` | `d81973dced223d6aea7bf9f6d4ead285494c656ea003b59072babefd25470c7b` |
| `savedstate-compose-desktop-1.3.6-8de11644e97845eaa45d9e74fdec755.jar` | `0f3d045c5fd7e1301ab6c38cd0778067b0484cf39acac1233be71a723a6a8075` |
| `savedstate-compose-desktop-1.4.0-84ed9710e312be7017fd7498fe747a.jar` | `c02a98b0c2b35cdde245c0bfe6e7ff453c7b6d06a5eb8681d25b7f54b874ea48` |
| `savedstate-desktop-1.4.0-e2a50762f9c6de234b04b12926df6b3.jar` | `e965ed7a011be83a271ac7d82249a776368479ee3a2b07948c3445b51d640856` |
| `shapes-desktop-7b755ceb88581a5c7451e4d34fcd5de3.jar` | `167a6a13a3e6a5593dec05ab7c66accec516dce189ead3f974837cda7dfa672b` |
| `skiko-awt-0.150.2-99a01d54f821b0ddb87ef3bbaec6f38.jar` | `6b36a9d9a931f5b4aedc3722ae9e769d13e945a8f18bd480340e625ea10e0171` |
| `skiko-awt-runtime-windows-x64-0.150.2-e64d9dee269939da66f9649f96039d7.jar` | `6e7849d221390f610482621d5da6ff8fcb79b5867b24231f31b09fe800ad3d46` |
| `slf4j-api-2.0.19-1ca3a2acac3d5947b37d9b5536c55829.jar` | `e91ff6d720609e7a194ffe758c3ed5c84e798617ae07b0a0f6a4fe229741b4bb` |
| `snakeyaml-engine-kmp-jvm-3.1.1-bc7d99132634c1aee4d114c8d7d7a9.jar` | `733e1347e3ec909e8a7ee199e48a64d0180569461b3bc08c8a6bb1335f5ce1bd` |
| `sqldelight-async-extensions-jvm-2.1.0-f02fcf79f99d5f2728e0fa5d684ce.jar` | `b14fbdce4acdd923faab8ca36da2d7aca51386cb0c6e8aaf2fab3979c91e640f` |
| `sqldelight-coroutines-extensions-jvm-2.1.0-a7cb9ee16648faf59f244e938a287.jar` | `001cc113f2a8da7173b111c0948cc7a49ae6056e083942adee582f035d3e4d69` |
| `sqlite-driver-2.1.0-39af9518b140f577356c5f605c699.jar` | `c24a7dd0048ab3ce4369b3353fceaf5d50222a79284f5594d9951ae0f3058d72` |
| `sqlite-jdbc-3.51.3.0-215af1db4dd2ec85ec332ae7e98f86.jar` | `3684ac5e9bd893cbe68eb0ac1708343f66be829b1d2b5ab317e783d05acd5aef` |
| `ui-desktop-1.12.2-c4ace5714b95bdaa8dfbefbef8c45514.jar` | `eaee42812c81cf1f1a925088bd7e847a343decbc3ccb1682f00f203123a51a17` |
| `ui-geometry-desktop-1.12.2-29a565e9b56c42fc9a78ad6247868345.jar` | `2cde44d95ba21654dcced3a3098bdd171b3ef5b17ef7fc6cec0d25983dbc9fa0` |
| `ui-graphics-desktop-1.12.2-6fa07bde255e7be1447cd8eabce6901d.jar` | `92fddd7609d77a803f7083b1b7dd5a651cba10be27c105361a5d0b3894932085` |
| `ui-text-desktop-1.12.2-5e3686245ced4825d1d811c323ec58fb.jar` | `672331d7e1440f2406f6a9b6d3d61475316cf622d0dbbe910e47bdbd69861c38` |
| `ui-tooling-preview-desktop-1.12.2-3548dd9011fded88e7f44967f5c29e4.jar` | `19f5005baa27dfbf3f435feed44dfba9c938ba386ac6753d00a67a270cd72231` |
| `ui-unit-desktop-1.12.2-7ef6fe1b7eef6348891d94869166a6f7.jar` | `7c4998f1224f241dbe88fa59701d697d598fe8979a4acaed717b8365d4cd9300` |
| `ui-util-desktop-1.12.2-8f9524bdc94dc578c1cf5d640b48d99.jar` | `bb81e9748c9bcadeaeb99bab647e21442e62e253a3a497a213c68e040cb2b385` |
| `urlencoder-lib-jvm-1.6.0-ea2ce9469a3f3fc3726e5aeca50e090.jar` | `8d0fd2aeb48d19dc49c563ebc00f274947e45f716c107535c12ead63decd688d` |

## Phase 12 summary — Task 12.3 (22 November 2026)

Every library and bundled artifact Phase 12 uses, in one list. Hosts are in `docs/privacy.md` ("Windows Phase 12 network hosts and libraries").

| Task | Component | Version / file | Licence | Same as Android? |
|---|---|---|---|---|
| 12.13 AutoEq | AutoEq headphone results, fitted to seven bands | `autoeq/profiles.tsv` (results at commit 7ae0f56) | MIT | Yes, the same list as Riff+ |
| 12.15 M4A export | FFmpeg mp4/ipod muxers and native `aac` encoder | Pinned FFmpeg `n8.1.3-32-g760d10603e-20261102` (already shipped) | LGPL-3.0 | **No: desktop-only** (Android uses its platform encoder) |
| 12.21 Sing | Spleeter 2-stems v1.4.0, ONNX fp32 | `sing/spleeter-2stems.onnx`, SHA-256 6fab07d7…640e4ce | MIT | Yes, the same file as Riff+ |
| 12.21 Sing | ONNX Runtime | `com.microsoft.onnxruntime:onnxruntime:1.31.1` | MIT | **No: desktop JVM artifact** (Android: `onnxruntime-android` 1.31.1) |
| 12.23 Blend | ZXing core | `com.google.zxing:core:3.5.3` | Apache-2.0 | Yes |

No other Phase 12 task adds a library. No Phase 12 component contacts a network host by itself.

## Phase 14 — Wi-Fi sync listener (Task 14.1, 23 November 2026)

- **`:riff-sync`** (internal pure-Kotlin project module, merged via `200d1108`, D17/D30): shared protocol, SPAKE2 pairing, AES-256-GCM framing, sync records and playback/queue messages. Adds no third-party library.
- **Ktor 3.6.0 (`io.ktor:ktor-http-cio:3.6.0`, `io.ktor:ktor-network:3.6.0`, `io.ktor:ktor-websockets:3.6.0`)** (Apache-2.0): declared directly in `desktop/build.gradle.kts` for `SyncListener` (`RawWebSocket` + `DefaultWebSocketSession`). All three artifacts were already in the pinned runtime graph (lines 246, 250, 259 above and `gradle/verification-metadata.xml`); zero new external jars or unverified artifacts were added. (`ktor-server-cio:3.6.0` / `ktor-server-websockets:3.6.0` are not present in the offline toolchain cache.)
- **Windows DNS-SD (`dnsapi.dll` via `riff_windows.dll`, Task 14.2, 23 November 2026)**: `native/riff-windows/riff_windows.cpp` links Windows' built-in `dnsapi` (`DnsServiceRegister` / `DnsServiceDeRegister`, already allowlisted in `scripts/desktop/audit-phase1-package.py`) to announce `_riff._tcp.local` while the Wi-Fi sync listener is active. Rebuilt `riff_windows.dll`: 472,576 bytes, SHA-256 `413557137d9809ca03d4c133cb000df1c49ef2d1c19b393ab89f41be169ed496`. Zero third-party libraries added.
- **Tasks 14.3–14.12 (23 November 2026)**: reuse `:riff-sync`, existing Windows DPAPI (`DpapiCredentialVault`), and SQLite schema 17 (`16.sqm`). Zero new third-party libraries or external hosts.

## Phase 13 summary — 0.40.0 desktop parity (Tasks 13.1–13.16, 23 November 2026)

Zero new external libraries, native binaries, or network hosts were added across Phase 13:
- **Automix overhaul (Tasks 13.1–13.5)**: reuses the existing bundled ONNX Runtime 1.31.1, beat model, Spleeter 2-stems model, and `DesktopDualDeckMixer`.
- **Cache reduction (Task 13.6)**: pure Kotlin over existing `PersistentAudioBlocks`, `ArtworkRepository`, `WindowsNetworkCost`, and Compose UI.
- **M1 texts, M3 desktop bug fixes, D32–D37 (Tasks 13.7–13.15)**: pure Kotlin + SQLite schema 18 (`17.sqm`, built-in FTS5 `trigram` tokenizer in Xerial SQLite JDBC 3.51.3.0).

## YAMNet removal — G5a (i), `NEW-01` (7 December 2026)

Owner decision **G5a = (i)**: Google Research YAMNet int8 (`models/yamnet-int8.onnx`, 4,981,238 bytes = 4.75 MiB,
Apache-2.0) leaves the desktop distribution. The model had zero production callers — `automix/SongEmbedding.kt`
keeps the `DesktopYamnetRunner`, `yamnetMoodTags` and `SongEmbeddingStore` code, but nothing in the running app loaded
the model — and the image never carried YAMNet's Apache-2.0 notice, which was the shipped-compliance gap recorded as
`NEW-01` (`AUDIO-16`). Changes:

- `copyDesktopYamnetModel` and its `processResources` dependency are gone from `desktop/build.gradle.kts`;
  `processResources` deletes any copy the retired task left in `build/generated/riffResources`, and
  `createDistributable` fails if `models/yamnet-int8.onnx` reaches `desktop-*.jar`. The release image loses 4.75 MiB
  and ships no Apache-2.0 model without its notice.
- `Phase15WaveETest` no longer requires the model: the real ONNX inference runs when the owner-approved Android
  asset is available as a local test fixture (or an older build's processed copy is still on the classpath), and the
  AudioSet mood-tag mapping and the nearest-neighbour store run unconditionally.
- No runtime library, host, download or provider field changed. "Sounds like this" and Calm sleep keep working from
  `SongEmbeddingStore` entries; nothing generates YAMNet embeddings until `AUDIO-16` gives the model a production
  caller with its licence file and NOTICE entry.

---
## Riff Desktop 0.51.0 Release Candidate Inventory (28 December 2026, `84dfeb4b`)
- **Packaged image**: `161,268,032` bytes across `190` files, ProGuard `7.8.0` as in 0.50.0
- **Installer**: `Riff-0.51.0.msi`, `115,642,640` bytes, SHA-256 `c4d4c119816e41f61ebdd4f6b1834fa4236a6d0c256f9a4fbbe0be7f25644367`
- **Worker IPC protocol**: `riff-audio/2.27`
- **`app/desktop.jar`**: `66,138,541` bytes, SHA-256 `b6ebb98dab834d1757ab901e1cd9c0fc3d923d2dfc4c12fe0cbc821fd3328baa`. Sing's model is no longer in it.

| Library in `app/native/` | Bytes | SHA-256 |
| :--- | ---: | :--- |
| `avcodec-62.dll` | `1,783,808` | `655291a70bfc02f8ad6aff28506f5f792a164165be1708ef635f15fd5ac9a40a` |
| `avformat-62.dll` | `1,002,496` | `87d085764f93169e0cb1414fcd74a01e81777942b3bd85673a51858b6ec518e4` |
| `avutil-60.dll` | `1,050,112` | `604b75ff4989f93ccff40549c75dcb5b146fb77fc30ed7100083bb1a23d7109d` |
| `jnidispatch.dll` | `273,408` | `5a7ff949f6d93d86491eb5b26b1cfc60051168a60622650224b89995ac420023` |
| `riff_audio.dll` | `1,001,984` | `ceac859dd81a40036701e5f655c5961120db17cc0484be76a449c0ab25e262ad` |
| `riff_webview.dll` | `470,016` | `57f5640b5d39ae77b9dbd88198f8eedb56532f1cd73ec65e7a5b3755e0ddd232` |
| `riff_windows.dll` | `502,272` | `55183ffb8506177e7e301eb7d4856477cd1dac6809abe618a222d20c5768065c` |
| `sqlitejdbc.dll` | `1,001,984` | `8e818f7c14603076055db70d0a6e3f7493f63737f54926bfe1a9fc847af9d5de` |
| `swresample-6.dll` | `296,960` | `b887ef363222841221d8bbf935c6c1a150255260dd99270f95b3319235dc463f` |
| `WebView2Loader.dll` | `160,320` | `8427b1fc58ec707813e5c0a51eb5d69397bb333250a7b891be4d3b123f1e0f1c` |

Origins and licences are those of the 0.50.0 table below. Only `riff_audio.dll` was rebuilt.

---
## Riff Desktop 0.50.0 Final Release Inventory (Generated 7 December 2026)
- **Version**: `0.50.0` (D19, matching Android `0.50.0`)
- **Distribution**: `desktop/build/compose/binaries/main-release/app/Riff` (ProGuard `7.8.0` shrunk, `obfuscate=false`, `optimize=false`, `joinOutputJars=true`)
- **Packaged Image Size**: `219,252,189` bytes (`209.10 MiB`) across `189` files
- **Windows MSI Installer**: `Riff-0.50.0.msi` — `175,526,088` bytes (`167.39 MiB`), SHA-256 `4b78787363d0baf74177d1e7626661b2370b224fa567287deb85826b033ddf04`
- **Worker IPC Protocol**: `riff-audio/2.26`

### Packaged Application JAR
| File | Bytes | SHA-256 |
| :--- | ---: | :--- |
| `app/desktop.jar` | `125,126,302` | `cdee676445966771a41a065157cb89d24c64c9d9fc80a35073566c43a3678b8a` |

### Packaged Native DLLs (`app/native/`, 9 libraries)
| Library | Bytes | SHA-256 | Origin / License |
| :--- | ---: | :--- | :--- |
| `avcodec-62.dll` | `1,783,808` | `655291a70bfc02f8ad6aff28506f5f792a164165be1708ef635f15fd5ac9a40a` | Audio-only FFmpeg 8.1 (`760d10603e`), LGPL-3.0-or-later |
| `avformat-62.dll` | `1,002,496` | `87d085764f93169e0cb1414fcd74a01e81777942b3bd85673a51858b6ec518e4` | Audio-only FFmpeg 8.1 (`760d10603e`), LGPL-3.0-or-later |
| `avutil-60.dll` | `1,050,112` | `604b75ff4989f93ccff40549c75dcb5b146fb77fc30ed7100083bb1a23d7109d` | Audio-only FFmpeg 8.1 (`760d10603e`), LGPL-3.0-or-later |
| `jnidispatch.dll` | `273,408` | `5a7ff949f6d93d86491eb5b26b1cfc60051168a60622650224b89995ac420023` | JNA 5.19.1 pre-extracted (`BOOT-09`), Apache-2.0 / LGPL-2.1 |
| `riff_audio.dll` | `1,001,984` | `0b6c521d3b9c17a30db0564929ed570a99586ecfd7a4557e910ac5827410a639` | Riff native audio bridge + SoundTouch 2.4.1, GPL-3.0 / LGPL-2.1+ |
| `riff_webview.dll` | `470,016` | `d3e24932acc7159f7604729646b9b5194c9bdb0cdef87d5b8137c033c3895679` | Riff WebView2 sign-in bridge (15 s watchdog), GPL-3.0 |
| `riff_windows.dll` | `499,712` | `7fae09d4f643152dbe3ca2f0ad2cceefb9b8b36b511fb5cc8b6b73a32f64d939` | Riff Windows SMTC + Media Foundation video reader (`G1=A1`), GPL-3.0 / MIT C++/WinRT |
| `swresample-6.dll` | `296,960` | `b887ef363222841221d8bbf935c6c1a150255260dd99270f95b3319235dc463f` | Audio-only FFmpeg 8.1 (`760d10603e`), LGPL-3.0-or-later |
| `WebView2Loader.dll` | `160,320` | `8427b1fc58ec707813e5c0a51eb5d69397bb333250a7b891be4d3b123f1e0f1c` | Microsoft.Web.WebView2 1.0.3650.58, BSD-3-Clause |

### Bundled Models & Typography Inside `app/desktop.jar`
| Asset | SHA-256 | Policy / License |
| :--- | :--- | :--- |
| `sing/spleeter-2stems.onnx` | `6fab07d704beb79a562f4f2244583400a688d34606e3108a8d6ff05a1640e4ce` | Kept bundled (`G5b=(i)`, D13), MIT |
| `automix/beat-this-small0-int8.onnx` | `0e8b1cf3608dba5459826e940df4f15982a06e420e7a4d2b0a1a04acc587e32c` | Automix beat tracker, MIT |
| `fonts/satoshi_variable.ttf` | `02ad131926aa46d282b6af73ad2bcaecb0ec6ef3b830a2f08dcabef44f1140ff` | Satoshi variable font (`G2=A`, `0.88x`), ITF FFL 2.0 (Inter fallback omitted) |
| `models/yamnet-int8.onnx` | *Omitted* | Removed per `G5a=(i)` (`NEW-01`, -4.75 MiB) |
