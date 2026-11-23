# Riff

Android music player (Kotlin, Compose, Media3), one `:app` module plus `:benchmark`. Build, checks and lanes: [README.md](README.md). Documentation index: [docs/README.md](docs/README.md).

## Releases

The latest release is 0.30.0 (Riff and Riff+), published on GitHub on 9 November 2026 ([release notes](docs/release-notes-0.30.0.md)); 0.21.0 was published on 6 November and 0.20.0 on 31 October. For how a release is built, signed and published, the owner's standing decisions, and how to set up a new laptop (the signing password must be restored there by the owner), read [docs/handover-0.20.0.md](docs/handover-0.20.0.md).

## Current Android work

0.30.0 (version code 36) is released; the next version has not been started. The supported floor is Android 12 / API 31 (owner, 8 November): never lower `minSdk`, and add no code, fallbacks or tests for Android 11 or older; Android 11 / API 30 work is out of scope. Do not resume its investigation or the reverted codec experiment. Follow [the active implementation plan](docs/feature-implementation-plan-0.30.0-2026-11-07.md) and its [Riff / Riff+ prerequisite](docs/riff-plus-split-plan-2026-11-07.md), including their verification logs. The old feature plan below is a shipped-feature record. Features 19, Listen Together on the same Wi-Fi (phase 8a), and 16, new-release alerts, are dropped (owner, 8 November): do not implement or resume them.

`riff` is the default edition; use `assembleRiffDebug` / `assemblePlusDebug` and the corresponding test/release tasks. Shared code stays in `app/src/main`; Plus-only code, model, libraries and rules stay in `app/src/plus` with neutral Riff seams in `app/src/riff`. Both use the same package, version and signing key. The PR lane checks both editions. Continuous implementation is authorized; publication, pushes and real-account writes retain their explicit owner gates. For feature phases 1–8 the owner (8 November) replaced the per-subphase PR lane with one full PR lane after all phases are implemented (focused checks per subphase), and asked for Riff's APK to be as small as possible, not merely under its ceiling, which the owner raised from 16 to 30 MiB on 12 November. Riff+ has no size limit (owner, 8 November): it exists to carry what Riff leaves out, so it bundles its models (Spleeter 2 stems for feature 20) rather than downloading them.

## The feature plan

Every feature of [docs/feasibility-glass-font-lyrics-artwork-2026-10-27.md](docs/feasibility-glass-font-lyrics-artwork-2026-10-27.md) (glass, Encore statistics, equalizer, Android Auto, Cast, Automix and more) shipped in 0.20.0, except those the owner dropped (6, 21 and 31). It is now a record, not a list of next features. What it still leaves open: Automix stage 3 and later (beat-matching, blocked by its own timing gate), and the "Not done" notes in its implementation log. Before working on any of those:

- Read the feature's section and its row in the implementation log.
- For Automix, the design reference is [docs/automix-engine-report-2026-10-28.md](docs/automix-engine-report-2026-10-28.md).
- The Automix overhaul plan is [docs/automix-audit-and-improvement-plan-2026-11-13.md](docs/automix-audit-and-improvement-plan-2026-11-13.md) (owner, 13 November): started on the owner's word; Phases 0 and 1 are done on the laptop (its implementation log). Start each later phase only when the owner says so.
- The Wi-Fi sync and remote control plan is [docs/wifi-sync-and-remote-plan-2026-11-14.md](docs/wifi-sync-and-remote-plan-2026-11-14.md) (owner, 14 November): version 0.40.0, released together with the desktop app, so check the desktop app's `PLAN.md` progress before each phase. Queued after the Automix overhaul and then the cache reduction plan (owner, 14 November); start each phase only when the owner says so.
- Line references in the plans are to commit 9ea71f4; check them against the current code.
- If the code or a measurement disagrees with the plan, update the plan in the same change and say why.
- Ask the owner before decisions the plan leaves open, and before anything that publishes, pushes or writes to their YouTube Music account.

Before calling a stage done: `python scripts/quality/verify.py --lane pr`.
