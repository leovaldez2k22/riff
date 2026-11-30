# Riff

Android music player (Kotlin, Compose, Media3), one `:app` module plus `:benchmark`. Build, checks and lanes: [README.md](README.md). Documentation index: [docs/README.md](docs/README.md).

## Releases

The latest release is 0.40.0 (Riff, Riff+ and the first Riff for Windows, an unsigned MSI with in-app updates off), published on GitHub by the owner on 28 November 2026 ([release notes](docs/release-notes-0.40.0.md)); tag `v0.40.0` is f3c61008 on `phone-0.40.0-rc2`, and `main` was brought up to it (c025d3af). 0.30.0 was published on 9 November, 0.21.0 on 6 November and 0.20.0 on 31 October. For how a release is built, signed and published, the owner's standing decisions, and how to set up a new laptop (the signing password must be restored there by the owner), read [docs/handover-0.20.0.md](docs/handover-0.20.0.md).

Supported platforms (owner, 30 November): official releases are Windows 10 (22H2) and later and Android 11 (API 30) and later, nothing else. Linux is not an official platform. The Linux port (e3926aa2: `.deb`/AppImage, `riff_audio_linux.cpp`, `LinuxOsAdapters.kt`, `.github/workflows/desktop-linux.yml`) is kept only to make a private standalone build for one friend of the owner, tested on that friend's distro. It never goes into a GitHub release, release notes or the release checklist, and it never blocks one.

## Current Android work

0.40.0 (version code 37) is released (28 November), together with the desktop app: Automix overhaul, cache reduction, Wi-Fi sync (shown) and misc fixes M1–M3, on Android 11 or later. The supported floor was Android 12 / API 31 (owner, 8 November). On 25 November the owner reopened Android 11 / API 30 as a target: lowering `minSdk` to 30, with version-checked fallbacks so Android 12+ behaves as before, is now in scope. Start from [the Android 11 handoff](docs/handoff-android-11-2026-11-06.md) (glass guards, link settings, the Cast start crash) and the 8 November API 30 seek-timing notes in the 0.30.0 feature plan's log. Never lower `minSdk` below 30, and add nothing for Android 10 or older. Follow [the active implementation plan](docs/feature-implementation-plan-0.30.0-2026-11-07.md) and its [Riff / Riff+ prerequisite](docs/riff-plus-split-plan-2026-11-07.md), including their verification logs. The old feature plan below is a shipped-feature record. Features 19, Listen Together on the same Wi-Fi (phase 8a), and 16, new-release alerts, are dropped (owner, 8 November): do not implement or resume them.

`riff` is the default edition; use `assembleRiffDebug` / `assemblePlusDebug` and the corresponding test/release tasks. Shared code stays in `app/src/main`; Plus-only code, model, libraries and rules stay in `app/src/plus` with neutral Riff seams in `app/src/riff`. Both use the same package, version and signing key. The PR lane checks both editions. Continuous implementation is authorized; publication, pushes and real-account writes retain their explicit owner gates. For feature phases 1–8 the owner (8 November) replaced the per-subphase PR lane with one full PR lane after all phases are implemented (focused checks per subphase), and asked for Riff's APK to be as small as possible, not merely under its ceiling, which the owner raised from 16 to 30 MiB on 12 November. Riff+ has no size limit (owner, 8 November): it exists to carry what Riff leaves out, so it bundles its models (Spleeter 2 stems for feature 20) rather than downloading them.

## The feature plan

Every feature of [docs/feasibility-glass-font-lyrics-artwork-2026-10-27.md](docs/feasibility-glass-font-lyrics-artwork-2026-10-27.md) (glass, Encore statistics, equalizer, Android Auto, Cast, Automix and more) shipped in 0.20.0, except those the owner dropped (6, 21 and 31). It is now a record, not a list of next features. What it still leaves open: Automix stage 3 and later (beat-matching, blocked by its own timing gate), and the "Not done" notes in its implementation log. Before working on any of those:

- Read the feature's section and its row in the implementation log.
- For Automix, the design reference is [docs/automix-engine-report-2026-10-28.md](docs/automix-engine-report-2026-10-28.md).
- The Automix overhaul plan is [docs/automix-audit-and-improvement-plan-2026-11-13.md](docs/automix-audit-and-improvement-plan-2026-11-13.md) (owner, 13 November): closed for 0.40.0 on 23 November (4.3 deferred, 4.4 accepted; never re-ask its rating). Check its implementation log before calling anything open.
- The Wi-Fi sync and remote control plan is [docs/wifi-sync-and-remote-plan-2026-11-14.md](docs/wifi-sync-and-remote-plan-2026-11-14.md) (owner, 14 November): version 0.40.0, released together with the desktop app, so check the desktop app's `PLAN.md` progress before each phase. Phases 1–4 shipped in 0.40.0, shown in every build (owner, 26 November); the 24 November live test counts for the cross-device checks and the rest were skipped for 0.40.0 (owner, 27 November; never re-ask). The touch remote (item 34) is on in both directions ([docs/touch-remote-plan-2026-11-23.md](docs/touch-remote-plan-2026-11-23.md)). The cache reduction plan ([docs/cache-reduction-plan-2026-11-13.md](docs/cache-reduction-plan-2026-11-13.md)) is done, and the misc fixes ([docs/misc-fixes-0.40.0-2026-11-20.md](docs/misc-fixes-0.40.0-2026-11-20.md)) closed at M3.
- Line references in the plans are to commit 9ea71f4; check them against the current code.
- If the code or a measurement disagrees with the plan, update the plan in the same change and say why.
- Ask the owner before decisions the plan leaves open, and before anything that publishes, pushes or writes to their YouTube Music account.

Before calling a stage done: `python scripts/quality/verify.py --lane pr`.
