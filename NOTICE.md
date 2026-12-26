# License and third-party notices

Riff is licensed under GNU GPL version 3. See [LICENSE](LICENSE).

The app depends on [InnerTubeX 0.13.2](https://github.com/MetrolistGroup/innertubex) and on
[QuackJS 0.1.4](https://github.com/MetrolistGroup/quackjs), which InnerTubeX uses to run YouTube's
challenges, each copyright its contributors and licensed under GNU GPL version 3. Both are fetched
from JitPack at build time. Riff's Android stream attestation adapter and JavaScript runtime
(`AndroidStreamTokenProvider.kt`, `AndroidTokenRuntime.kt`) are adapted from its GPL-3.0 harness
(`HarnessTokenProvider.kt` and `BrowserRuntime.kt`); copyright the InnerTubeX contributors.

Design reference images and retired prototype assets are not bundled in the APK.

The app bundles [Inter 4.1](https://github.com/rsms/inter) (the variable font), copyright The Inter Project Authors,
under the SIL Open Font License 1.1. See [licenses/INTER-OFL.txt](licenses/INTER-OFL.txt).

The desktop app bundles [Satoshi](https://www.fontshare.com/fonts/satoshi) (the variable font), copyright Indian Type
Foundry, under the ITF Free Font License 2.0, which allows embedding it in apps but not sharing the font file itself. It
is therefore not in this repository: a build reads it from the git-ignored `local-fonts/` folder and falls back to Inter
without it. See [licenses/SATOSHI-ITF-FFL.txt](licenses/SATOSHI-ITF-FFL.txt).

From the 0.30.0 edition split, Riff+ alone bundles Automix's beat model, [Beat This!](https://github.com/CPJKU/beat_this) `small0`, converted to ONNX and its
weights quantized to int8 (`assets/automix/beat-this-small0-int8.onnx`), copyright 2024 Institute of Computational
Perception, JKU Linz, Austria, under the MIT License. See [licenses/BEAT-THIS-MIT.txt](licenses/BEAT-THIS-MIT.txt).
`BeatModel.kt` ports its pre- and post-processing from that code.

Riff+ and Riff Desktop bundle the 2-stems model of [Spleeter](https://github.com/deezer/spleeter) (release v1.4.0), copyright 2019-present
Deezer SA, under the MIT License, for Sing: its weights converted to ONNX at full precision (`assets/sing/spleeter-2stems.onnx`,
[scripts/sing](scripts/sing/convert_spleeter.py)). See [licenses/SPLEETER-MIT.txt](licenses/SPLEETER-MIT.txt). `SingDsp.kt` ports
its transform from Spleeter's code. Spleeter is described in Hennequin, Khlif, Voituret and Moussallam, "Spleeter: a fast and
efficient music source separation tool with pre-trained models", Journal of Open Source Software 5(50), 2154 (2020),
doi:10.21105/joss.02154. As its authors ask: separate only music you have the rights to use; Sing keeps what it makes on
your device and never shares it.

Riff+ bundles [ONNX Runtime 1.32.0](https://github.com/microsoft/onnxruntime) for Android, and Riff Desktop (1.31.1) its JVM
package (`com.microsoft.onnxruntime:onnxruntime`, with its Windows native library) for Sing, copyright Microsoft
Corporation, under the MIT License. See [licenses/ONNXRUNTIME-MIT.txt](licenses/ONNXRUNTIME-MIT.txt). Its native library
contains third-party components listed in ONNX Runtime's
[ThirdPartyNotices.txt](https://github.com/microsoft/onnxruntime/blob/v1.32.0/ThirdPartyNotices.txt).

Riff+ bundles [YAMNet](https://github.com/tensorflow/models/tree/master/research/audioset/yamnet) (Google Research AudioSet),
exported to ONNX and dynamically quantized to int8 (`assets/audio/yamnet-int8.onnx`), under the Apache License 2.0, for
on-device audio similarity embeddings and mood tags ("Sounds like this" and Sleep queue). See
[licenses/YAMNET-APACHE-2.0.txt](licenses/YAMNET-APACHE-2.0.txt).

Riff+ and Riff Desktop bundle headphone profiles from [AutoEq](https://github.com/jaakkopasanen/AutoEq) (results at commit 7ae0f56,
20 July 2025), copyright 2018-2022 Jaakko Pasanen, under the MIT License; see [licenses/AUTOEQ-MIT.txt](licenses/AUTOEQ-MIT.txt),
which is also carried inside the list (`assets/autoeq/profiles.tsv` on Android, `autoeq/profiles.tsv` on desktop). Riff fitted each profile to its seven bands
([scripts/autoeq](scripts/autoeq/README.md)). The measurements behind them are those AutoEq credits, named in the app on every
profile: oratory1990, crinacle, Innerfidelity, Rtings, Headphone.com Legacy, HypetheSonics, Super Review, Kuulokenurkka,
Auriculares Argentina, Bakkwatan, DHRME, Fahryst, Filk, Harpo, Hi End Portable, Jaytiss, Kazi, Regan Cipher, RikudouGoku,
Ted's Squig Hoard, ToneDeafMonk, freeryder05 and kr0mka.

YouTube Music and YouTube are trademarks of Google LLC. This is an independent client and is
not affiliated with or endorsed by Google or YouTube.


## Watch, the video side of Riff (1.0, 27 December 2026)

None of these are part of Riff Lite. Riff contains no code of the services below; it asks them over the internet.

- **SponsorBlock**, by Ajay Ramachandran and contributors ([sponsor.ajay.app](https://sponsor.ajay.app)): the marked parts of videos, and with DeArrow the titles viewers wrote. Its database and API are under [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/). Riff shows the marks as they are and is free of charge.
- **Return YouTube Dislike**, by Dmitrii Selivanov and contributors ([returnyoutubedislike.com](https://returnyoutubedislike.com)): the number of dislikes. It is an estimate, not YouTube's own number.
- **AiSList** ([github.com/Override92/AiSList](https://github.com/Override92/AiSList)), kept by volunteers, CC BY-NC 4.0: channels whose videos are made by AI. It is fetched only while hiding them is on.
- **Morphe Patches** ([github.com/MorpheApp/morphe-patches](https://github.com/MorpheApp/morphe-patches), GPLv3): how a question about a video is packed was learnt from its Ask patch. Riff is under the same licence.
- **Jellyfin** is named because Riff can connect to a Jellyfin server. Riff holds none of its code and is not part of that project.

## Other components

Every other runtime dependency, its version and its declared license is listed in
[docs/dependency-license-audit.csv](docs/dependency-license-audit.csv) and summarized in
[docs/dependency-license-inventory.md](docs/dependency-license-inventory.md): Apache-2.0 for AndroidX (CameraX too, Riff+ only), Kotlin,
Ktor, OkHttp, Okio, Coil, Guava and ZXing (Riff+ only, for the blend code), MIT for SLF4J, and Google's Android SDK terms for the
Google Play services parts Cast uses (closed source, distributed by Google). That inventory is declared metadata, not a
legal review.

## Desktop feasibility preview (1 November 2026)

The opt-in desktop module uses JetBrains Compose Multiplatform 1.12.2 (Apache-2.0), with Skiko/Skia native rendering dependencies. Inter is reused unchanged under SIL OFL-1.1; its license is bundled in the desktop resources. Native transitive notices and corresponding source inventory must be audited before distributing an installer; this preview is not a release artifact.


## Windows walking skeleton (2 November 2026)

The opt-in desktop app now bundles SQLDelight 2.1.0 (Apache-2.0), Xerial SQLite JDBC 3.51.3.0 (Apache-2.0/BSD-2-Clause declared upstream), Ktor 3.6.0 (Apache-2.0), and InnerTubeX desktop 0.11.2 with QuackJS 0.1.2 (GPL-3.0). Native audio dynamically links FFmpeg `n8.1.3-32-g760d10603e-20261102`, supplied by BtbN under LGPL-3.0; see [license](licenses/FFMPEG-LGPL-3.0.txt), [native build/provenance](native/riff-audio/README.md), and [pinned downloads](native/riff-audio/dependencies.json). Zig 0.15.2 is used only for compilation and is not shipped. Local music test recordings and downloaded provider acceptance audio are excluded from the packaged app. These local acceptance builds do not establish public release license/source compliance; complete native transitive notices and corresponding sources remain a release gate.

## Windows lyrics transliteration (3 November 2026)

The desktop module uses ICU4J 78.3 from Unicode, under Unicode License v3 with its included historical third-party notices. The complete upstream release license is retained in [licenses/ICU4J-78.3-LICENSE.txt](licenses/ICU4J-78.3-LICENSE.txt) and copied into desktop resources. The Any-Latin; Latin-ASCII transform runs locally and its mechanical output is labelled Auto. Source-provided romanization takes precedence. No new translation or transliteration network destination is introduced.


Riff Desktop's canonical equalizer ports Riff Android's `EqualizerCurve.kt` and `PcmEqualizer`
to independent Float32 decoder decks. The section layout and equalizer design follow the
[BitChord](https://github.com/kushagrasinghx/BitChord) reference documented in Riff's Feature 10
plan (GPL-3.0; reference revision 04a4a83). The Android PCM16 comparison processor is isolated
test source and is not distributed.

Riff Android's `ChunkedStreamDataSource` adapts the design of `ChunkedDataSource` and the range sizes of
`PlayerClient.rangeBytesFor` from [BitChord](https://github.com/kushagrasinghx/BitChord) (GPL-3.0; revision b690dc1).


Riff Desktop's Float32 pitch-preserving tempo engine includes unmodified [SoundTouch 2.4.1](https://www.surina.net/soundtouch),
copyright Olli Parviainen and contributors, LGPL version 2.1 or later. Full license:
[licenses/SOUNDTOUCH-LGPL-2.1.txt](licenses/SOUNDTOUCH-LGPL-2.1.txt). The pinned corresponding source archive
is retained at `native/riff-audio/vendor/soundtouch-2.4.1.tar.gz` and supplied with the desktop native notices.

Riff Windows integration uses Microsoft C++/WinRT 3.0.260818.1, copyright Microsoft Corporation,
under the MIT license in [licenses/CPPWINRT-MIT.txt](licenses/CPPWINRT-MIT.txt). The generator is
build-only; generated projection code is compiled into riff_windows.dll. Native pins are retained in
native/riff-windows/dependencies.json.

Riff Desktop uses Google's Material Design rounded icon vector data (Apache License 2.0), matching the
rounded icon family selected by Android's SettingIcons.kt. SVG paths were converted to Compose ImageVector
constants without adding an icon dependency. Source URLs and SHA-256 pins are in the application's
META-INF/material-icon-sources.json; full license: licenses/MATERIAL-ICONS-APACHE-2.0.txt.
Shuffle/Repeat vectors are copied from Riff Android RoundedTransportIcons.kt; the logo path is the canonical
Android launcher foreground.

Optional desktop mood photographs are acquired at runtime from owner-approved Openverse/Wikimedia discovery and Android-policy image hosts. They are not bundled with this distribution. Each cached photograph retains its author, source page and reported CC0/Public Domain/CC BY/CC BY-SA license metadata, shown with the image.

Desktop lyrics are requested at runtime from the owner-approved Better Lyrics (including QQ/Kugou),
NetEase, lrc.red, LRCLIB, YouTube Music and Lyrics.ovh services. Returned lyrics are not bundled in this
application. The panel retains the source name and source page; service text and timing are cached
locally per scope. Source matching, guest-version checks and parsers are adapted from Riff Android's
own GPL-3.0 implementation. The existing Ktor CIO dependency supplies the dedicated metadata client.

Desktop sign-in includes the signed x64 WebView2Loader.dll and native SDK headers from Microsoft.Web.WebView2 1.0.3650.58. Copyright Microsoft Corporation; BSD-3-Clause package license: licenses/WEBVIEW2-BSD-3-CLAUSE.txt. Evergreen WebView2 Runtime is a separately installed prerequisite and is not bundled.


Riff Desktop uses ZXing core 3.5.3, copyright its contributors, under the Apache License, Version 2.0. The license is reproduced in licenses/ZXING-APACHE-2.0.txt and packaged under META-INF/licenses. ZXing reads and draws Blend QR codes locally; no camera library is bundled.

## Riff Desktop 0.50.0 native & packaging updates (7 December 2026)

- Riff Desktop's audio worker dynamically links a reproducible audio-only LGPLv3 build of FFmpeg 8.1 (`760d10603ecd7ea1e47a5787b2c7d47d5bc257f2`, `avutil-60.dll`, `swresample-6.dll`, `avcodec-62.dll`, `avformat-62.dll`; built via `scripts/desktop/build-ffmpeg-audio-only.sh` with Zig 0.15.2 and NASM, retaining corresponding LGPLv3 source archive `ffmpeg-760d10603e-source.tar.gz` and `licenses/FFMPEG-LGPL-3.0.txt`).
- Video decoding for Animated covers, Podcasts Watch and Radio Watch uses Windows Media Foundation (`IMFSourceReader`, built into Windows 10 22H2+ via `mfplat.dll` / `mfreadwrite.dll`) inside `riff_windows.dll`; no third-party video codec DLLs are bundled.
- Riff Desktop omits the unused YAMNet ONNX model (`yamnet-int8.onnx`) while keeping Spleeter 2-stems (`spleeter-2stems.onnx`, MIT) and Beat This! (`beat-this-small0-int8.onnx`, MIT) bundled.
- Packaged ICU4J 78.3 retains Unicode License v3 (`META-INF/licenses/ICU4J-78.3-LICENSE.txt`) and the transliteration/word-break tables required for `Any-Latin; Latin-ASCII` while omitting unused collation, time-zone, currency and unit data tables.


Desktop's all-silence shortening rules are adapted from AndroidX Media3 1.11.1
(SilenceSkippingAudioProcessor), The Android Open Source Project, under Apache License 2.0.
See licenses/MEDIA3-APACHE-2.0.txt. Media3 itself is not linked into the desktop player.
