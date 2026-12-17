# Riff 0.50.1 (version code 40) and Riff for Windows 0.50.0

**Android 11 or later**, 64-bit ARM phones, and **Riff for Windows 0.50.0** on Windows 10 (22H2) or Windows 11 (x64). Android 0.50.1 is an Android-only patch; the release also carries the unchanged Riff for Windows 0.50.0 installer (`Riff-0.50.0.msi`, unsigned). Both phone editions use the same certificate as 0.20.0 to 0.50.0 (SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`), so either **updates 0.50.0 in place**: downloads, the queue, history, pins, settings and placed widgets are kept.

## Stream playback and attestation

- **Token requests use the WebView's own user agent.** Riff no longer sets a spoofed Linux Chrome user agent in the token WebView; the attestation watch page asks for the desktop layout (`app=desktop`) and all three token requests send the WebView's own user agent. BotGuard fingerprints the engine, and the mismatched agent made YouTube reject tokens after roughly 1 MB of media.
- **Player configuration** now comes from the `MetrolistGroup/faraday` registry (`player_configs.json`), the source the pinned extractor library accepts. A cached player bootstrap without `signatureTimestamp` is ignored instead of being reused.
- **Video and live client selection:** a request with a picture excludes the tokenless `VISIONOS_SABR` profile and the non-SABR `WEB_REMIX` profiles, while keeping tokenized `WEB_REMIX_SABR` as a fallback. Live stations with a picture continue to exclude the Music clients; a live station asked for sound only is unchanged.
- **InnerTubeX 0.13.2** (with QuackJS 0.1.4) replaces 0.11.2.
- Debug builds log sanitized extractor diagnostics (`RiffExtractor`): the library message becomes a fixed slug and only whitelisted, shape-checked fields are kept. URLs, tokens, cookies, media IDs and exception messages are never logged.

## Player backdrop

- **No more seam across white covers.** The player backdrop's seam and deck gradients now use full-panel coordinates and smooth stops, so white and off-white covers no longer show a sharp horizontal line where the cover fades into the controls.
- The seam scrim is suppressed under a white cover's deck scrim so the lower deck is darkened once, not twice, and the deck scrim share is lowered from 0.75 to 0.68. A pixel-level render test covers both white and non-white covers.

## Version

- Riff and Riff+ now build as **0.50.1** (version code 40). Both editions keep the same package, certificate and version code as 0.50.0.

## Riff for Windows 0.50.0

This release also carries the unchanged `Riff-0.50.0.msi` (Windows 10 22H2 / Windows 11 x64, unsigned, in-app updates off), first published on 14 December 2026. It preserves existing data in `%LOCALAPPDATA%\Riff\stable\`; its features, fixes and known limits are in the [0.50.0 release notes](release-notes-0.50.0.md).

## Known limits

- **Riff for Windows is unchanged at 0.50.0**; the 0.50.1 release includes the same 0.50.0 MSI with its separately pinned provider and unsigned installer.
- **Android 11 (API 30) emulator timing:** `SeekTimingDeviceTest` failed its 500 ms seek-timing assertions on the API 30 emulator (Riff 68/69, Riff+ 67/69; ready times about 520–603 ms, with the `moving` checks under 1,000 ms). All other tests passed. This is the same known API 30 emulator timing behavior recorded for [0.50.0](release-notes-0.50.0.md) and 0.45.0, not a change in 0.50.1.
- **Emulator packaging probe with the 0.21.0 upgrade fixture:** the signed 0.21.0 fixture contains `libonnxruntime.so`, which segfaults when the x86_64 emulator translates its ARM64 code (on both API 31 and API 36 images), so the probe's `edition-switch`/`upgrade` gates cannot complete here. The 0.50.1 ARM64 APKs are unaffected; a direct in-place 0.50.0 → 0.50.1 Riff upgrade was verified separately.
- The limits listed for [0.50.0](release-notes-0.50.0.md) still apply, except where this page changes them.

## Candidate

**0.50.1** for Android (Riff and Riff+, version code 40), built from commit `34577476` (`sourceState = clean`).

- **Unit suites:** Riff 2,453 tests (330 suites) and Riff+ 2,642 tests (376 suites), 0 failures, 0 errors, 0 skipped.
- **PR lane** (`pr-20261217T104418Z` on `f680f251`): **PASS_LOCAL** on all 9 gates for both editions (script tests, static checks, build, artifact identity, JVM tests, release lint, release content, APK checks and solver seam).
- **Emulator lanes** (headless x86_64 emulators, network off):
  - **API 31:** Riff 81/81 **PASS_LOCAL** (`emulator-20261217T115305Z`); Riff+ 81/81 **PASS_LOCAL** (`emulator-20261217T120658Z`).
  - **API 33:** Riff 81/81 **PASS_LOCAL** (`emulator-20261217T122159Z`); Riff+ 81/81 **PASS_LOCAL** (`emulator-20261217T123406Z`).
  - **API 36:** Riff 82/82 **PASS_LOCAL** (`emulator-20261217T124754Z`); Riff+ 82/82 **PASS_LOCAL** (`emulator-20261217T130215Z`).
  - **API 30:** Riff 68/69 (`emulator-20261217T113342Z`); Riff+ 67/69 (`emulator-20261217T131538Z`); the only failures are the known `SeekTimingDeviceTest` timing assertions listed under Known limits.
- **Packaging lane** (`packaging-20261217T143646Z`): `source-archive`, `release-identity` and `checksums` **PASS**; `edition-switch` and `upgrade` could not complete because the signed 0.21.0 fixture's `libonnxruntime.so` segfaults under the emulator's ARM64 translation (see Known limits).
- **In-place upgrade check (Riff, API 31 emulator):** `0.50.0` (code 39) installed, then `0.50.1` (code 40) installed with `adb install -r`: `firstInstallTime` unchanged, version 39 → 40, and 0.50.1 launched to `MainActivity`.
- **License audits:** Riff 266 resolved dependencies, Riff+ 267; none unresolved. Both APKs verified against the pinned certificate `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`.

| File | Package, version | Size | SHA-256 |
|---|---|---:|---|
| `riff-0.50.1.apk` (Riff) | `com.musicglass.personal`, 0.50.1 (40) | 12.80 MiB (`13,418,566 B`) | `df80ff93e1bee6b7be61ae8b4ed661ef61e154d333dc172d0e0d1a86388286e3` |
| `riff-plus-0.50.1.apk` (Riff+) | `com.musicglass.personal`, 0.50.1 (40) | 130.79 MiB (`137,143,763 B`) | `7e2213766702a2d7b43851024e0ed1fd4ccee5c368bb6c21e41c02d6326e9939` |
| `Riff-0.50.0.msi` (Riff for Windows, unsigned) | Windows 10 22H2 / 11 x64, 0.50.0 (unchanged) | 170.83 MiB (`179,130,592 B`) | `5c17fb2eacab8ba63ba89486c9e2e86af54a710f79c815bf6591587b156822ec` |

The GPLv3 source archive `riff-0.50.1-source.zip` is generated from the tagged release commit; its SHA-256 is in `artifacts/release/0.50.1/SHA256SUMS.txt`.
