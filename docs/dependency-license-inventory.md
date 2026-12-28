# Dependency, asset and code inventory for 0.10.0

Regenerated 15 October 2026 (Q17) for Riff 0.10.0-rc1 (version code 22). The result was regenerated again on
24 October 2026 after lyrics translation was removed (Q18-101), which took ML Kit and everything it brought out.
Checked for 0.10.0 (version code 33) on 24 October 2026: the release script's audit of rc11 resolved the same 210
release dependencies as `dependency-license-audit.csv`; colours were the only change after it.

**This is an inventory of declared metadata. It is not legal advice, a legal review or a certification of compliance.** It lists what the build resolves and what each artifact's Maven metadata says its license is. Nobody has read every included notice file or compared every license's conditions with GPL-3.0 distribution.

## How it is made

```bash
./gradlew --offline :app:dependencies --configuration releaseRuntimeClasspath > dependencies.txt
python scripts/audit_dependency_licenses.py dependencies.txt
```

The script reads each resolved coordinate's POM from the local Gradle cache and writes [dependency-license-audit.csv](dependency-license-audit.csv). No network is used. A POM with no license stays unresolved unless the upstream license is recorded in the script (Guava, SLF4J). `scripts/build-release-candidate.ps1` does the same for each edition of a candidate, writing `<edition>-license-audit.csv` beside it, never this file.

## Result

**0.30.0 (9 November 2026), from the signed candidates' graphs.** The tracked CSV follows Riff+, the superset; each
candidate's own audit sits beside it (`riff-license-audit.csv`, `riff-plus-license-audit.csv`). None unresolved.

| Edition | Resolved | Apache-2.0 | Android SDK License | GPL-3.0 | MIT |
|---|---:|---:|---:|---:|---:|
| Riff | 246 | 235 | 6 | 4 | 1 (`slf4j-api`) |
| Riff+ | 256 | 244 | 6 | 4 | 2 (`slf4j-api`, ONNX Runtime) |

Riff+ adds ONNX Runtime 1.31.1 (MIT) and, for the blend scanner, CameraX 1.4.2 (`camera-core` also declares BSD for
libyuv), ZXing `core` 3.5.3, `auto-value-annotations` 1.6.3, `concurrent-futures-ktx` and `tracing-ktx`. ZXing's and
AutoValue's POMs declare no license; both upstream repositories are Apache-2.0, recorded in the script. Riff drops ONNX
Runtime and the models.

Earlier:

247 resolved release runtime dependencies on 5 November 2026, after the upgrade to InnerTubeX 0.11.2: 243 licenses from POM declarations, 4 from upstream sources (three Guava modules, SLF4J). None unresolved. (31 October, with ONNX Runtime: 237. 29 October, after Cast: 235.)

| Declared license | Artifacts |
|---|---:|
| Apache-2.0 (under three spellings) | 235 |
| Android Software Development Kit License (Google Play services: `play-services-base`, `-basement`, `-cast`, `-cast-framework`, `-flags`, `-tasks`) | 6 |
| GNU GPL-3.0 (`innertubex`, `innertubex-android`, `quackjs`, `quackjs-android`) | 4 |
| MIT (`slf4j-api`, and one artifact declaring "MIT License") | 2 |

**Changed 5 November 2026 (InnerTubeX 0.7.2 to 0.11.2):** `quickjs-kt` and its native QuickJS are gone; QuackJS 0.1.2 (Kotlin, GPL-3.0, from JitPack) replaces them. Ktor goes to 3.6.0, OkHttp to 5.5.0, Okio to 3.18.2, and `kaml` 0.79.0 (Apache-2.0) comes in. The audit CSV has the rest.

**Closed 24 October 2026:** the seven artifacts under Google's proprietary terms (ML Kit and the Play services parts it brought) are gone with lyrics translation (Q18-101), and so are the Firebase components and Google data-transport libraries ML Kit used. Every artifact left is under an open-source license.

**Reopened 29 October 2026 (Feature 19, Cast):** `androidx.media3:media3-cast` 1.11.1 brings Google Play services' Cast
framework 22.3.1 and five Play services parts under Google's Android SDK terms, closed source, plus AndroidX
MediaRouter 1.8.1 and the AppCompat and Fragment libraries it needs (Apache-2.0). The plan accepted this for Cast. Play
services' Firebase data transport comes with them. Its uploader (`transport-backend-cct`) has to stay in the build,
because the Cast library refers to its classes and R8 refuses a release without them, but Riff's manifest removes its
registration, so the Cast library's own usage reports have nowhere to go and are dropped on the phone (see
`docs/privacy.md`).
Cast does nothing on a phone without Play services.

**Added 29 October 2026 (Feature 9, skip silence on streams):** `androidx.media3:media3-inspector` 1.11.1 (Apache-2.0), Media3's
own extractor behind the `MediaExtractor` API. It needs nothing beyond `media3-exoplayer`, which Riff already has.

## Main components

| Component | Version | License / source |
|---|---|---|
| Riff (this repository) | 0.10.0-rc1 | GNU GPL-3.0; root `LICENSE` |
| InnerTubeX, QuackJS | 0.13.2, 0.1.4 (JitPack) | GNU GPL-3.0; [InnerTubeX](https://github.com/MetrolistGroup/innertubex), [QuackJS](https://github.com/MetrolistGroup/quackjs) |
| AndroidX: Compose BOM, Activity, Media3 (with Cast), MediaRouter, Profile installer | 2026.09.00 (Kyant branch, 13 Nov; 2026.06.01 in 0.30.0), 1.13.0, 1.11.1, 1.8.1, 1.4.1 | Apache-2.0; [AndroidX](https://github.com/androidx/androidx) |
| Google Play services Cast framework (through `media3-cast`) | 22.3.1 | Android Software Development Kit License; closed source |
| Kotlin, kotlinx coroutines and serialization | 2.4.10, 1.11.0, 1.11.0 | Apache-2.0; [Kotlin](https://github.com/JetBrains/kotlin) |
| Ktor client | 3.6.0 | Apache-2.0; [upstream](https://github.com/ktorio/ktor) |
| OkHttp, Okio | 5.5.0, 3.18.2 | Apache-2.0; [OkHttp](https://github.com/square/okhttp), [Okio](https://github.com/square/okio) |
| Coil | 3.3.0 | Apache-2.0; [upstream](https://github.com/coil-kt/coil) |
| Guava (transitive) | 33.3.1-android | Apache-2.0; [upstream](https://github.com/google/guava) |
| SLF4J API (transitive) | 2.0.18 | MIT; [license](https://www.slf4j.org/license.html) |
| ONNX Runtime for Android (`com.microsoft.onnxruntime:onnxruntime-android`), native code for arm64 | 1.31.1 | MIT; [upstream](https://github.com/microsoft/onnxruntime), `licenses/ONNXRUNTIME-MIT.txt`; in releases from 0.20.0; Riff+ only after the edition split |
| ZXing core (`com.google.zxing:core`), Riff+ only | 3.5.3 | Apache-2.0; [upstream](https://github.com/zxing/zxing); makes and reads the blend code (feature 24, from 0.30.0) |
| Kyant Backdrop (`io.github.kyant0:backdrop`) and Shapes (`io.github.kyant0:shapes`), both editions, from 0.40.0 | 2.0.1, 1.2.1 | Apache-2.0 (POM); [upstream](https://github.com/Kyant0/AndroidLiquidGlass). Brings JetBrains Compose 1.12.0 wrappers (Apache-2.0) and `org.jetbrains:annotations` 26.1.0 (Apache-2.0). AAR and Gradle module SHA-256 values recorded in verification-metadata.xml match Maven Central's published ones (13 Nov). |
| CameraX (`androidx.camera:camera-camera2`, `-lifecycle`, `-view`, with `-core` and `-video`), Riff+ only | 1.4.2 | Apache-2.0; [upstream](https://developer.android.com/jetpack/androidx/releases/camera); the blend scanner (feature 24, from 0.30.0) |
| Lottie for Android (`com.airbnb.android:lottie`, `lottie-compose`), full Riff only | 6.7.1 | Apache-2.0; [upstream](https://github.com/airbnb/lottie-android); plays the like animations YouTube has for some videos (Watch, from 1.0). SHA-256 values in verification-metadata.xml match the files on Maven Central (24 Dec). |
| Tests only, never in the APK: JUnit, Robolectric, AndroidX Test, Macrobenchmark | 4.13.2, 4.17, 1.5.0, 1.5.0 | EPL-1.0 (JUnit); Apache-2.0 (the rest) |

The build obtains dependencies from Google Maven, Maven Central and JitPack, checked against `gradle/verification-metadata.xml`.

## InnerTubeX provenance (plan 2 S03, 19 October 2026)

InnerTubeX resolves only from JitPack, which builds it from the upstream tag on demand. What Riff accepts is fixed
by hash in `gradle/verification-metadata.xml` (`verify-metadata` is on), so a rebuilt or replaced artifact fails
the build instead of being used:

| Artifact | SHA-256 |
|---|---|
| innertubex-android-0.7.2.aar | `c4c3b4de9c7f943a08ea4fc5c655de05eec289d959906ee971fd52b0dbf07bcc` |
| innertubex-android-0.7.2.module | `e6ed5b4bee292bdddf7416a7ad3f3d022f1f8b0e82eb46a0c6eff52352550517` |
| innertubex-0.7.2.module | `012f046e60e7138faf366fc2515fc15b9d0a0d2a84ec97ef4eb62950385374cd` |
| innertubex-android-0.7.2.pom (not verified by Gradle; recorded here) | `76bba4251a1f238a0d5f8e52343ca39bb4bfd7114b743a71ddbba4d424297016` |
| innertubex-0.7.2.pom (as above) | `69eb404da7fe7e9cec19e8adec8e3edeef4b29f78916543c1e49d7e768ad1a4d` |

The cached files on this computer match the recorded hashes.

Upstream source, fetched with the owner's approval on 20 October 2026:

| Item | Value |
|---|---|
| Tag | `v0.7.2` of github.com/MetrolistGroup/innertubex (GitHub tags API) |
| Commit | `195bac930073233fd2450edc5589033528cccd43` (the tag's commit; also the archive's zip comment) |
| Source archive | `innertubex-0.7.2.zip` from github.com/MetrolistGroup/innertubex/archive/refs/tags/v0.7.2.zip, 516,084 bytes, SHA-256 `af42ab2d091b5e378f44555b03283a9407136c4e07ca6565a9e39079674f908a`; 249 entries, no unsafe paths; `VERSION_NAME=v0.7.2` |
| Kept at | `.toolchain/innertubex-0.7.2-src/` (not tracked; nothing in it was built or run) |

Read from that source: `RemotePlayerConfigStore.validatedSourceUrlOrNull` accepts only HTTPS addresses under
`MetrolistGroup/faraday` on raw.githubusercontent.com, cdn.jsdelivr.net and github.com (releases), as the compiled
0.7.2 classes showed; Riff's ZemerTeam address is refused (Q18-041, left as it is by the owner). The JitPack AAR
is not rebuilt from this source: that fallback (S03 action 3) was declined by the owner (D9), so the link between
this source and the hashed AAR rests on JitPack building the tag.

### InnerTubeX 0.11.2 and QuackJS 0.1.2 (5 November 2026)

The tables above record 0.7.2. The same terms apply to the upgrade: JitPack's builds, fixed by hash in
`gradle/verification-metadata.xml`, with no rebuild from source.

| Artifact | SHA-256 |
|---|---|
| innertubex-android-0.11.2.aar | `8cef66c32ffd8a31d03c893cbed6d2cec688c442e30ff999298071824a6f7397` |
| innertubex-0.11.2.module | `0775959c71e0cc0348498cf05a905bc9d1e04eb4c55597c3a866f1e48d95ef7f` |
| quackjs-android-0.1.2.aar | `dc98b90789e5335df4edabcb31abdba4354a03f45a33fbfb65d5ffc1ea6d062f` |
| quackjs-0.1.2.module | `354c41b3b29a93a370edfccb7f6d025fb62c45bd7f44414f42cfaf4e00e2cf0d` |

InnerTubeX source read: tag `v0.11.2`, commit `c863ddf15be01a1abfa4630329bdc0a1e95f1531`, in a temporary folder, not kept
in this repository, and nothing in it was built or run. **QuackJS's source has not been read or kept.** Keeping both
sources for a release, as the GPL-3.0 corresponding-source duty may need, is still to do.

Read from that InnerTubeX source: `validatedSourceUrlOrNull` still accepts only `MetrolistGroup/faraday`, so Riff's
ZemerTeam address is still refused, and `configuredUrl()` then returns nothing. Riff therefore asks for no remote player
config. The library's own addresses in its source are YouTube's, plus Faraday's on GitHub used only when configured.

### InnerTubeX 0.13.2 and QuackJS 0.1.4 (17 December 2026)

The same JitPack terms and GPL-3.0 duties apply to the 0.50.1 upgrade: builds fixed by hash in
`gradle/verification-metadata.xml`, with no rebuild from source. Riff now uses the library's accepted
`MetrolistGroup/faraday` player-config registry (`registry/player_configs.json`) in place of the refused ZemerTeam
address. The 0.13.2 source has not been read or kept in this repository; keeping it for a release remains to do.

| Artifact | SHA-256 |
|---|---|
| innertubex-android-0.13.2.aar | `c214cea680d26b285f15d1d136a7e4f94ebf6c8aebc41f5df132cbeea9241028` |
| innertubex-android-0.13.2.module | `99288927ccbd6bab2003d402f6324191c8d5367ace979893afdc024022932845` |
| innertubex-0.13.2.module | `ba20e62c60c446b08a9a48d606acd6bbc27adb96097ab36fad26675b12da6eed` |
| quackjs-android-0.1.4.aar | `844bcc72f11c7e2b16af827561f35622231bbca06b5f7101fbcb900eb6dab836` |
| quackjs-android-0.1.4.module | `e3eee881abe353131a992e868c3bccbdd254bd0ac7f56e9f9649b1c93bf192c8` |
| quackjs-0.1.4.module | `a8826478610990e67d6b9f626838b24b353ae4db57e8d00a83296147600f0396` |

## Assets in the APK

| Asset | Provenance |
|---|---|
| Inter 4.1 variable (`res/font/inter_variable.ttf`, axes `opsz` 14–32 and `wght`) | The Inter Project Authors, SIL OFL-1.1; `licenses/INTER-OFL.txt`. `InterVariable.ttf` taken unchanged from `Inter-4.1.zip` of the official release (github.com/rsms/inter/releases/tag/v4.1, downloaded 28 October 2026). SHA-256: zip `9883fdd4a49d4fb66bd8177ba6625ef9a64aa45899767dde3d36aa425756b11e`, font `4989b125924991b90d05b2d16e0e388c48f7d5bb8b30539bbf9c755278d0ccaf`. The zip's `LICENSE.txt` matches `licenses/INTER-OFL.txt`. |
| Four display fonts of the year-end story (`assets/toybox/*.woff2`, 0.46.0): Anybody (900), Caprasimo, Shrikhand, Unbounded (900) | SIL OFL-1.1, none with a reserved name; `licenses/ANYBODY-OFL.txt`, `CAPRASIMO-OFL.txt`, `SHRIKHAND-OFL.txt`, `UNBOUNDED-OFL.txt`, from github.com/google/fonts. The Latin web files of Google Fonts, downloaded 4 December 2026 and bundled; nothing is fetched when the story plays. SHA-256: anybody `6aae34ba305e191dec2c980e2843249fc6db04c01ddf4f4e489c2e7f32c252f1`, caprasimo `b1969861df075a84958e7085a04de23f57a2fb6872be63d15dfaad0963c181e5`, shrikhand `ae958e0da508cb9c0094ce2a2cd2ce142756cc434d88ecd3f353c3f80749da9d`, unbounded `d84ca6bdf94ebb12a42e2d6f08ceb3437c6b8b1411575fcd0a370d60b54c0040`. |
| The story's page (`assets/toybox/*.html`, `*.js`, `*.css`) | Written for Riff; every shape is drawn by the page. No library, picture or sound file. |
| 20 fallback covers (`res/drawable-nodpi/cover_fallback_01..20.webp`) | Generated for Riff on 2 October 2026 with an image-generation tool; prompts and process in [licenses/placeholder-art.md](../licenses/placeholder-art.md) |
| Launcher icon, liked-songs art, widget backgrounds and controls (`res/drawable/*.xml`) | Vector drawings in this repository; history in Git (Riff+ expands to 256 generated launcher icons across 16 designs × 16 colours from 0.40.0) |
| Spleeter 2-stems, fp32 ONNX (`assets/sing/spleeter-2stems.onnx`, 78.6 MB) | Deezer SA, MIT, `licenses/SPLEETER-MIT.txt` (the code's LICENSE; its `paper.md` says the pre-trained models are MIT too). Converted on this PC from the v1.4.0 `2stems.tar.gz` (SHA-256 `f3a90b39…`, matching Deezer's published checksum) by `scripts/sing/convert_spleeter.py`. The full edition only, from 0.30.0 (feature 20, Sing); since 1.0 not in the APK but downloaded on first use from the GitHub release `models-1`, checked against its SHA-256 (debug builds still carry it). |
| Beat This! `small0`, int8 ONNX (`assets/automix/beat-this-small0-int8.onnx`, 4.7 MB, SHA-256 starting `0e8b1cf3`) | CPJKU (JKU Linz), MIT, `licenses/BEAT-THIS-MIT.txt`; exported and quantized on this PC from the published `small0` checkpoint ([stage 4 groundwork](automix-stage4-groundwork-2026-10-30.md)). In releases from 0.20.0; Riff+ only after the edition split. |
| YAMNet, int8 ONNX (`assets/audio/yamnet-int8.onnx`, 4,981,238 bytes / 4.75 MiB) | Google Research AudioSet, Apache-2.0, `licenses/YAMNET-APACHE-2.0.txt`; exported to ONNX and dynamically quantized to int8 for on-device similarity embeddings and mood tags ("Sounds like this" and Sleep queue). Riff+ only, from 0.40.0. |
| Icons in screens | Material icons from `androidx.compose.material:material-icons-extended`, Apache-2.0 |

Not in the APK: the generated test audio (`app/src/androidTest/assets/quality/audio`, made by `scripts/quality/generate_audio_fixtures.py`, test APK only), the fixture provider answers (`scripts/quality/generate_provider_fixtures.py`), the design reference images (`references/`), and the rc20 screenshots (`docs/images/`). Until 0.45.0 Home's mood photographs (and still those of Riff for Windows) are fetched at run time from Openverse and Wikimedia Commons with their creator and license (CC0, public domain, CC BY, CC BY-SA) and are not bundled.

**Decided (D3, 19 October 2026):** the four design reference images in `references/` (R01 to R04), supplied by the owner on 27 September 2026 as visual references with no recorded copyright holder, stay tracked for the owner's use but are left out of the source archive: `scripts/package-source.ps1` skips them and the packaging lane refuses an archive that contains them (Q19G).

Earlier versions of this file listed generated demo audio and a motion loop. Neither is in the source or the APK any more.

## Code adapted from elsewhere

- `AndroidStreamTokenProvider.kt` and `AndroidTokenRuntime.kt` are adapted from InnerTubeX's GPL-3.0 harness (`HarnessTokenProvider.kt`, `BrowserRuntime.kt`); copyright the InnerTubeX contributors. See `NOTICE.md`.
- No other source file is known to be copied from another project. This has not been checked by a tool.

## Desktop feasibility module (1 November 2026)

Opt-in with `-PriffDesktop=true`: JetBrains Compose Multiplatform Gradle plugin and desktop runtime 1.12.2, Apache-2.0 (https://github.com/JetBrains/compose-multiplatform). Kotlin/compiler remain 2.4.10. Gradle verification metadata records resolved dependency SHA-256 values. Inter and its OFL license are copied from the existing audited Android assets. A complete Skiko/Skia native transitive license audit is still required before desktop distribution; the Android dependency totals above do not describe the desktop runtime.


## Windows Phase 1 additions (2 November 2026)

The desktop graph now actually consumes SQLDelight sqlite-driver/coroutines-extensions 2.1.0, SQLite JDBC 3.51.3.0, Ktor CIO/content negotiation/JSON 3.6.0 and InnerTubeX desktop 0.11.2 with QuackJS 0.1.2 (both raised 5 November 2026). JAR checksums are in Gradle verification metadata. Native FFmpeg LGPLv3 shared libraries and the build-only Zig compiler have archive size/SHA-256 pins in `native/riff-audio/dependencies.json`; the actual FFmpeg revision and dynamic-linking/source obligations are documented in `native/riff-audio/README.md`. These additions are outside the Android inventory totals. The SQLite session is real SQLite; the old custom map/file database survives only in component-test sources. Full native transitive notices/source distribution are still a Phase 5 release gate, not inferred from this inventory.

## Windows Phase 3 lyrics (3 November 2026)

ICU4J `com.ibm.icu:icu4j:78.3` is now a direct desktop dependency, reusing the existing verified artifact and Gradle SHA-256 entry. Unicode License v3 plus upstream historical notices are copied unchanged from the release-78.3 LICENSE into `licenses/ICU4J-78.3-LICENSE.txt` and the desktop resource license directory. It replaces Android's built-in ICU API for the same offline transform; it is outside the Android artifact totals. The transform is mechanical, not a pronunciation or translation guarantee. References: https://unicode-org.github.io/icu/userguide/transforms/general/ and https://github.com/unicode-org/icu/blob/release-78.3/LICENSE .


## Windows Automix work in progress (4 November 2026)

The desktop analysis port consumes the official CPU Java artifact `com.microsoft.onnxruntime:onnxruntime:1.31.1` (MIT), matching Android's runtime version. Official JVM/platform documentation: https://onnxruntime.ai/docs/get-started/with-java . The existing 4,655,416-byte owner-approved Beat This! small0 int8 asset is reused verbatim, SHA-256 `0e8b1cf3608dba5459826e940df4f15982a06e420e7a4d2b0a1a04acc587e32c`. Existing complete ONNX Runtime and Beat This! notices are copied into desktop resources. No model network download is performed at runtime. Dependency verification and actual desktop inference remain pending at this work-in-progress boundary; this does not claim Automix player integration.
