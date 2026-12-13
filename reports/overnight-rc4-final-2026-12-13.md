# Overnight report: rc4 rebuilt as the final 0.50.0 (12–13 December 2026)

The owner asked at night on 12 December to put the day's work into rc4, run the full suites, emulator and PR lanes, and build rc4. All of it is done. **Nothing was pushed, tagged or published; no account was written to; no signing key was made; the owner's phone was not touched.**

## What went into rc4

Local branch `phone-0.50.0-rc4` was fast-forwarded from `186b510c` to the pinch-zoom batch (no merge commit). The morning rc4 stays reachable as the local branch `phone-0.50.0-rc4-morning`. rc4 is now built from `bae0fa82`.

| Change | Commits | Checked on the phone (12 Dec, debug build) |
|---|---|---|
| Pinch to zoom in the full-screen video player: fit size up to 3×, snap and lock at full screen until the fingers spread about 2 cm further, one-finger move, zoom pill | `db79c76d`, `4866ae7e`, `011ab568` | Yes |
| Full-screen vibration: two 51 ms full-amplitude thuds | `22658cbe` | Yes ("feels right") |
| Smooth record background on artist pages (`TinyCover` softened before stretching) | `4866ae7e` | Yes |
| Listen / Watch player: a music video's channel name opens the artist | `da0021cc` | Yes |
| Home live shelf: only a shelf of stations on air is moved to the 6th–10th place; Home reads three pages again | `d77d9787`, `b1aabd8a`, `ba32c31e` | Nothing to see on the owner's feed (no such shelf) |
| Release notes for the above | `383151a8` | — |
| Lint fix found by the PR lane | `bae0fa82` | — |

## Checks

| Check | Result | Evidence |
|---|---|---|
| PR lane on `383151a8` | **FAIL**: release lint `NonObservableLocale` in both editions (the zoom pill used `Locale.getDefault()` in a composable); the build gate failed with it; every other gate passed | `artifacts/quality/lanes/pr-20261212T182024Z` |
| PR lane on `bae0fa82` (fix: the pill reads `LocalConfiguration`'s locale) | **PASS_LOCAL**, all 9 gates, both editions; unsigned Riff 12.69 MiB | `pr-20261212T185508Z` |
| Emulator lane API 36, Riff / Riff+ | **PASS_LOCAL** 82/82 / 82/82 (includes the new `ZoomedSurfaceDeviceTest`) | `emulator-20261212T193027Z`, `emulator-20261212T194532Z` |
| Emulator lane API 31, Riff / Riff+ | **PASS_LOCAL** 81/81 / 81/81 (`DownloadTimeLimitDeviceTest` starts at API 35) | `emulator-20261212T200031Z`, `emulator-20261212T201114Z` |
| Candidate build, clean worktree of `bae0fa82`, `-Offline` | Riff 2,420 and Riff+ 2,609 unit tests, 0 failures; release lint, content check and licence audits pass; both APKs carry the pinned certificate | `artifacts/quality/rc4-rebuild-20261213/` |

The morning build's crossfade emulator flake did not recur. Not run: the 0.45.0 upgrade trial (no manifest, packaging or data format change; rc3's trial stands), a benchmark or any phone timing.

## rc4 files

`artifacts/release/0.50.0-rc4/`. Both are `com.musicglass.personal` 0.50.0 (39), certificate SHA-256 `e45ac43b9d1c658c03ace002abb4c482cc3d63214a5f8509c801e404c91ff798`.

| File | Size | SHA-256 |
|---|---:|---|
| `riff-0.50.0.apk` | 12.7 MiB (13,321,670 B), under the 30 MiB ceiling | `5b01c353a6a1fa290e991699c0c52803bcb2e09fc4e7a1b01b8e125f629f0669` |
| `riff-plus-0.50.0.apk` | 130.7 MiB (137,047,003 B) | `df59e72f874164bf7de91d3a1db3941b896f93384b2a6479e85e2e1df9bdd466` |

Cleared on 13 December at the owner's word ("remove all redundancies"): the rc2, rc3 and morning rc4 APK folders and the lanes' clean-build scratch (about 3.3 GB) went to the Recycle Bin, keeping each lane's result files in `artifacts/quality/evidence-<commit>/`; the branches `phone-0.50.0-rc2`, `phone-0.50.0-rc3`, `phone-0.50.0-rc4-morning` and `nova/fs-video-pinch-zoom` were deleted (all fully in `phone-0.50.0-rc4`). The release notes' Candidate section, the CHANGELOG and CLAUDE.md record the rebuild.

## Phone (13 December, 08:06, owner's word)

The new rc4 Riff+ was installed in place over the morning rc4 on the owner's phone (data kept; first install 31 October unchanged); the installed `base.apk` hashes to `df59e72f…d466`, the rc4 Riff+ file. The side-by-side debug app (`com.musicglass.personal.debug`) was uninstalled. Riff was not opened.

## For the owner

Publishing 0.50.0, the tag and pushing `phone-0.50.0-rc4` are yours.
