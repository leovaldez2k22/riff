# Handover: 0.45.0 release, paused 30 November 2026 (about 21:30 IST)

> **Update, 1 December 2026, 05:30: done. Only publishing is left, and the owner does it.** The owner gave the go-ahead on the night of 30 November.
>
> - **Desktop lyrics timing** defaults to +0.2 s, like the phone (455808ff). The 120 lyrics tests pass.
> - **Emulator runs**, all PASS:
>   - Riff and Riff+ on API 30.
>   - Riff+ on API 36.
>   - Riff on API 36 failed once, in `LocalDataTransferDeviceTest#exportThenImportAfterTheDataIsGoneRestoresItAndStartsNothing` (a leftover file in `cache/local-data-transfer`), and passed when run again. The cause is not found; it looks like a one-off.
> - **Desktop:** lane PASS_LOCAL. Full suite: 2,021 tests, 0 failures.
> - **PR lane:** PASS_LOCAL on 81ae3627 (`pr-20261130T193346Z`).
> - **Signed candidates** from 81ae3627, built in the clean worktree `C:\Volume D\Riff-0.45.0`:
>   - Riff 10.4 MiB and Riff+ 128.8 MiB, both with certificate e45ac43b…;
>   - the MSI, 225.9 MiB; the package audit passes and it contains Satoshi;
>   - the source zip.
>
>   They are in `artifacts/release/0.45.0-rc1`. The digests are in `docs/release-notes-0.45.0.md` (bbd147ea).
> - **GitHub:**
>   - pushed `work/0.50.0-overnight` and `phone-0.45.0-rc1`;
>   - tag `v0.45.0` (annotated) is on 81ae3627;
>   - `main` was fast-forwarded to bbd147ea;
>   - the **draft** release "Riff 0.45.0" holds five files, each digest checked against the local copy.
> - **Not done:**
>   - `docs/desktop/sbom.md` was not regenerated from the 0.45.0 image.
>   - The signing password is still stored as plain text.
> - **After the owner publishes:** update the "Releases" line in CLAUDE.md, and mark 0.45.0 published in the CHANGELOG.


The owner paused the release work here. Pick it up from **Where it stopped**.

- **Branch:** `work/0.50.0-overnight`. The name is a leftover: the version is **0.45.0, code 38**, for the phone and the desktop app alike.
- **Last commit:** `b59a9730`.
- **Not pushed:** the branch is ahead of `origin/work/0.50.0-overnight`.
- **Untracked, left alone:** five files in `reports/`, plus `tmp/` (lane logs). They are not part of the release.

## Owner's decisions for 0.45.0 (30 November)

- **Platforms:** official releases are Windows 10 (22H2) or later and Android 11 or later. Linux is only a private build for one friend and never goes into a release (CLAUDE.md, 72597d3b).
- **Lyrics +0.2 s default:** the uncommitted edit found at 15:29 is in (e1d25368).
- **The three High audit findings get fixed before release.** Done, see below.
- **8-hour desktop soak:** skipped. The release notes say it was not repeated. Never re-ask.
- **Emulators:** API 30 and 36 only. The owner declined downloading the API 31 and 33 images. Planned runs: Riff and Riff+ on each.
- **Font:** the desktop app ships with Satoshi. `local-fonts/Satoshi-Variable.ttf` was downloaded from Fontshare and matches `docs/desktop/sbom.md` (SHA-256 `02ad1319…40ff`). It is git-ignored.

## Done

| Commit | What |
|---|---|
| e1d25368 | Lyrics default offset +200 ms on the phone, with its tests |
| 72597d3b | CLAUDE.md: supported platforms |
| ca0b42e3 | **Sync:** a playlist record declares its song count (`"n"`), and a partial or cut-short copy is never applied (`riff-sync/SyncPlaylists.kt`, used by the phone and `:desktop-data`) |
| d53a5e85 | **Phone backup:** the new copy is written whole as `riff-backup-<owner>.next.jsonl` before the real file is rewritten, so a complete copy always exists |
| ae899c7c | **Desktop:** an output-monitor failure is reported as `OUTPUT_MONITOR_FAILED` and retried; it no longer fails `LoadQueue` setup or `SetOutputDevice` |
| d685bc66 | `reports/audit-revision-2026-11-30.md` records the three fixes |
| 5680be3d | `docs/release-notes-0.45.0.md` drafted; the candidate table is still empty |
| 3495eb89 | Static-check findings: one-tap pairing and playlist text moved to strings.xml, QR scanner tokens, two files back under 700 lines |
| 10815775 | Lint `SuspiciousIndentation` in AudioTransitionCoordinator; PlaybackDefaultsTest uses its own store |
| b59a9730 | PrivacyDataScreenTest's notice list made thread-safe (a flaky race in the test) |

**PR lane: `PASS_LOCAL` at b59a9730, both editions, all nine gates.** Evidence: `artifacts/quality/lanes/pr-20261130T150005Z`. The three runs before it failed on the findings fixed above.

## Where it stopped

The emulator lane had just started (its emulator was started with a window by mistake; run it headless, as below): Riff on API 30 (`riff-glass-30` on port 5580). It was stopped at the owner's request during instrumentation, so it has no result. The emulator is shut down, its stale device lock is removed, and Gradle daemons are stopped. Nothing is installed anywhere except on that emulator.

To restart, from Git Bash in the repo:

```
export ANDROID_AVD_HOME="$PWD/.toolchain/avd" ANDROID_HOME="$PWD/.toolchain/sdk" ANDROID_SDK_ROOT="$PWD/.toolchain/sdk"
"$ANDROID_HOME/emulator/emulator.exe" -avd riff-glass-30 -port 5580 -no-window -no-snapshot-save -no-boot-anim -no-audio   # headless, in the background; boots in about 50 s
python scripts/quality/verify.py --lane emulator --allow-install --serial emulator-5580 --edition riff
```

Each check needs the Gradle toolchain environment: `ANDROID_HOME` and `ANDROID_SDK_ROOT` set to `.toolchain/sdk`, `JAVA_HOME` set to `.toolchain/jdk-21.0.12.1+1`, and `GRADLE_USER_HOME` set to `.toolchain/gradle-user-home`. There is no `local.properties`. `verify.py` sets these itself.

**Do not edit files while a lane runs.** An edit fails `artifactIdentity` with "Source changed during evidence run".

## Left, in order

1. **Emulator lanes:** Riff on API 30, then Riff+ on API 30 (`--edition plus`), then the same two on `riff-glass-36`. Known quirks, from the Android 11 handoff:
   - API 30's `SeekTimingDeviceTest` can go just over 500 ms on the emulator.
   - The API 36 AVD once had a `wm size` override.
2. **Desktop:** `python scripts/quality/verify.py --lane desktop --offline`, then the full suite `.\gradlew.bat -PriffDesktop=true :desktop:test` (the desktop release checklist).
3. **Signed candidates.** The tree must be clean, so build in a fresh `git worktree` of a release branch, for example `phone-0.45.0-rc1` from the final commit.
   - Phone: `scripts\build-release-candidate.ps1`. The keystore and `password.txt` are in `.toolchain/signing/`. Check the certificate `e45ac43b…`.
   - Desktop: `:desktop:createDistributable`, `python -I scripts/desktop/audit-phase1-package.py`, then `:desktop:packageRiffMsi`. Never use Compose's `packageMsi`. The build log must have no "uses Inter" warning.
   - Regenerate the `docs/desktop/sbom.md` inventory from the release image.
   - The Kotlin daemon needs `-Xmx5g` (memory note), and the Gradle daemons should be stopped afterwards.
4. **Release notes:** fill in the candidate table in `docs/release-notes-0.45.0.md`: commit, branch, sizes, SHA-256. Add that the emulator runs covered API 30 and 36 only. Update `CHANGELOG.md`.
5. **Owner gates (ask each time):** push the branch, merge into `main`, tag `v0.45.0`, then draft the GitHub release with Riff, Riff+, the MSI, the source zip and `SHA256SUMS.txt`. **The owner publishes.**

## Worth telling the owner

- `.toolchain/signing/password.txt` holds the signing password in plain text, since `password.dpapi` was renamed `.old-laptop`. `docs/release-signing.md` says to re-encrypt it with DPAPI on this laptop.
- `reports/audit-revision-2026-11-30.md` still lists Medium findings that were not fixed. The release notes name the user-facing ones, such as the Cast sleep timer and widget acting on the local player.
- Desktop playlists that contain local files sync to the phone without those files. If the phone then edits the playlist, the desktop copy loses them. This was found while fixing the oversized-playlist bug and is not fixed.
