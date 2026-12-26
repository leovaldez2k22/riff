# Riff desktop 0.40.0 release checklist

PLAN.md Task 11.9. Drafted 20 November 2026 (overnight). Claude does not publish: every box below that signs, uploads or pushes is the owner's.
0.40.0 ships as one GitHub release with Riff, Riff+ and the desktop installer (D20).

## Before the candidate

**Owner, 28 November 2026:** the open items in this section and under Clean-VM install are skipped for 0.40.0 and listed as untested in the release notes (the owner is not a developer and asked Claude to handle the release; publication still waits for the owner's yes).

- [x] Automix overhaul, cache reduction, Wi-Fi sync and misc updates merged, in that order (0.40.0 scope, 14 November). **Paper check, night of 27 November 2026:** the four phone pieces are on `main` (0.40.0 notes, final PR lane 480be4c4, Android 11 00403a78, sync shown 0e59f875). `desktop/foundation` and `main` have diverged: 52 `main` commits are not on the desktop branch and 585 desktop commits are not on `main`. (Corrected 28 November: the desktop branch is `desktop/foundation`; `work/desktop` is the phone branch, `main` plus 0e59f875.) Seven phone commits (23–25 November, including 171cc0f1 raw TCP sync) exist only on `desktop/foundation`, so the signed phone candidates from 0e59f875 lack them and must be rebuilt after the merge. Open until the owner merges them (no merge was made tonight). **Done 28 November 2026:** merged on `phone-0.40.0-rc2` (2029e330, then 465205c2 for the last four desktop commits); the rc2 APKs were rebuilt from c41d00c4, and 465205c2 changed no `app/` file.
- [ ] Phases 6–8 owner screen and listening sessions done; Phase 4 and Task 5.13 physical checks done. **Paper check, night of 27 November 2026 (PLAN.md):** still unticked there: Phase 4 Tasks 4.3, 4.5, 4.7, 4.9, 4.10, 4.12 (overlay, keys/headset, WM_APPCOMMAND keep-or-delete, Explorer restart, visible close-to-tray, powercfg); Task 5.13 (Snap hover and Win+Z **passed 27 November** in `unfinished-acceptance.md`, so only the real HWND lifecycle note is left); Phase 6 Tasks 6.1–6.17, Phase 7 Tasks 7.1–7.10, Phase 8 Tasks 8.1–8.7, each held on a screen, Native or listening acceptance (7.9 output switching **passed 27 November**; 7.6 loopback correlation needs the machine alone). Many of these were seen in the 22–27 November owner sessions but the PLAN boxes were never ticked against them; reconciling them is a morning job with the owner.
- [ ] Task 11.2 file associations: only accepted codecs, nothing taken over silently; "Open with Riff" reaches the running instance on a clean VM.
  - Build the installer with `:desktop:packageRiffMsi` (output `desktop/build/riff-installer/`), never Compose's `packageMsi`, whose installer lacks the native DLLs and the audio worker.
- [ ] Task 11.5 install helper and rollback tested with test keys on a clean VM. Updating stays disabled until this passes.
- [ ] Task 11.6 keyboard-only journey and reduced motion (offscreen audits pass); the NVDA journey is dropped (owner, 27 November: it will not happen; earlier optional, PLAN.md D38). **Night of 27 November 2026 (Claude on screen):** Ctrl+K focuses search; Tab and Shift+Tab move through chips, the close X, the logo, mood cards and the sidebar with a visible pink ring; Enter on the sidebar's Home opens it. Not clean: no ring at the stop after the logo (the search field shows an empty grey dropdown), on the selected "All" chip, and after Enter navigates to a page (focus is invisible). Reduced motion not walked. **28 November 2026 (Claude on screen):** walked with Reduced motion on, and again off on the same page. It makes no difference to focus: the ring shows (at once) on the Lyrics chip, Clear, the recent-search chips and their ✕, and the mood cards; Shift+Tab steps back; Enter on a mood card opens it. No ring on the first stops after Ctrl+K (the field, its dropdown, the selected All chip) or after Enter opens a page, as on 27 November. Stays open for those rings.
- [ ] Task 11.7 screen acceptance: UI-01 to UI-17 have evidence or a recorded hold. **Paper check, night of 27 November 2026:** `phase-3-night-acceptance.md` holds the seventeen journeys but no PASS/FAIL/HELD receipt per ID: UI-06 has a bounded rerun pass (maximize/expanded/restart variants open); UI-15/UI-16 have partial Encore evidence (story PNG save held by automation); the rest have none recorded. Open.
- [x] Task 11.8 final eight-hour soak after the last audio change: PASS, 0 unexplained underruns, flat heap and handles. **Run 3 PASS 28 November 2026** (ONNX arena off, 78819694; recorded in PLAN.md 11.8, 50bee06b).
- [ ] Parity register has no `to do`. **Paper check, night of 27 November 2026:** `parity-register.py` reports 330 Android files, none missing, **14 `to do` rows**: account and sign-in (AccountProfile, AccountScreen, AccountSession, SignInDesign, SignInFlow, SignInScreens, ProviderSessionManager), tokens (AndroidStreamTokenProvider, AndroidTokenRuntime), provider (ProviderCatalogRepository, ProviderLibraryRepository, YouTubeMusicProvider) and the updater (UpdateInstallUi, UpdateInstaller, waiting on Tasks 11.4–11.5). Open.

## Lanes (Claude can run these)

- [x] `.\gradlew.bat -PriffDesktop=true :desktop:test` — full suite passes. **Passed night of 27–28 November 2026 at e9691834:** 1,798 tests, 0 failures, 1 skipped (Kyant timing spike, by design), with `--rerun-tasks`. The first run's one failure (the actor guard's `runBlocking` count after the live route) was fixed in e9691834. Re-run after any later source change.
- [x] `local-fonts/Satoshi-Variable.ttf` is on the build machine with the SHA-256 in `docs/desktop/sbom.md`, and the build log has no "uses Inter" warning (owner, 21 November 2026: the font stays out of git under its licence). **Checked night of 27–28 November 2026:** SHA-256 matches; tonight's `createDistributable` log has no "uses Inter" warning.
- [x] `:desktop:createDistributable`, then `python -I scripts/desktop/audit-phase1-package.py` — 8 native DLLs, system imports only, jar hashes written. **Passed night of 27–28 November 2026 (image at e9691834):** `PACKAGED_PHASE1_AUDIT_PASS 8 native libraries, 90 jars`. Repeat on the release build. **Release build, 28 November 2026 (3795d170, `phone-0.40.0-rc2`):** PASS, 8 native libraries, 90 jars; `Riff-0.40.0.msi` built by `:desktop:packageRiffMsi`, no "uses Inter" warning.
- [x] `python scripts/quality/verify.py --lane pr` for the phone editions (Riff and Riff+). **PASS_LOCAL night of 27–28 November 2026 on `work/desktop` at 0e59f875 (`main` plus the sync-shown commit)** (script-tests, static, build, artifactIdentity, jvm, lint, release-content, apk, solver-seam). Re-run if `main` changes or after the desktop merge. **After the merge:** PASS on `phone-0.40.0-rc2` (`pr-rc2-0.40.0-20261128T1631`, the other session); 465205c2 and 0a2bfcfc change no `app/` file, so it was not re-run (owner, 28 November 2026).
- [x] `python scripts/quality/verify.py --lane desktop --offline` on `phone-0.40.0-rc2` after the second merge. **PASS_LOCAL 28 November 2026 at 0a2bfcfc** (`desktop-20261128T135705Z`: compile, unit, provider-jvm). Source drift is advisory: 64 desktop–phone port pairs lag phone commits merged in (Settings sections, lyric timing wiring, startup phases), none a failure.
- [x] `docs/desktop/sbom.md` inventory regenerated from the final image. **Regenerated night of 27–28 November 2026 (39a68908)** from tonight's image; redo it from the release image (`riff_audio.dll`'s hash changes on every rebuild). **Redone from the release image, 28 November 2026.**

## Owner decisions (D11)

- [x] Code-signing certificate and who holds it; its SHA-256 recorded as the publisher pin (plus the next one during a rotation). **Owner, 28 November 2026: 0.40.0 ships unsigned.** There is no certificate, so there is no publisher pin; Windows shows SmartScreen's "Windows protected your PC" warning on install (More info → Run anyway).
- [x] Update host(s) for the allow-list, and the update-manifest signing key (kept off this laptop's repo). **Owner, 28 November 2026: in-app updates stay off in 0.40.0.** `DesktopUpdateClient` is constructed nowhere, so no update host is contacted; new versions come from GitHub Releases by hand. Task 11.5 waits for a later version.
  - **Owner, 26 December 2026: the check for new versions is on from the next Windows release.** `WindowsUpdateChecker` reads GitHub's release list once a day, and a pop-up on the start page or Home opens the release page. Installing stays by hand, and the signed pipeline above stays unused.
  - For each release this means: raise `riffDesktopVersion` in `desktop/build.gradle.kts`, attach the installer as exactly `Riff-<version>.msi`, and do not mark the release as a prerelease. Otherwise nobody is told about it.
- [x] Revocation policy for installs: `Online` is the default. **Not applicable in 0.40.0** (no signature and no updater).

## Clean-VM install (Windows 10 22H2 x64 and Windows 11 x64)

**Owner, 28 November 2026:** the Windows 10 checks are skipped for 0.40.0; Riff for Windows still supports Windows 10 22H2 (D40 unchanged). Its only evidence is the read-only import check below. The Windows 11 list still applies.

Run the list on both. Windows 10 (owner, 25 November 2026) needs a Windows 10 22H2 machine or VM; this laptop runs Windows 11 and has no Hyper-V or Sandbox. On Windows 10 also check: square window corners and no Snap Layouts (expected), media keys and the lock-screen media card (SMTC), sign-in with and without the WebView2 runtime, and Wi-Fi sync discovery (DNS-SD).

Read-only check, 25 November 2026 (night, from the package audit of the 0.40.0 image): the eight packaged native libraries import 43 system DLLs, and every one ships with Windows 10 22H2 (Win32 DLLs, the UCRT `api-ms-win-crt-*` sets, and the WinRT core sets, which date from Windows 8). That covers DLLs, not individual functions or WinRT classes: a Windows 11-only call would show only on a real Windows 10 run.


- [ ] Install the MSI as a standard user; no admin prompt beyond what MSI requires.
- [ ] Profile with a non-ASCII user name: data lands in `%LOCALAPPDATA%\Riff\stable\`.
- [ ] Existing data from an earlier build moves there once and nothing else is deleted.
- [ ] Offline first run opens and plays a local file.
- [ ] Start-menu entry and icon correct; no desktop shortcut.
- [ ] Uninstall asks whether to keep data, and honours the answer.

## Publish (owner only)

- [x] Sign the MSI; confirm `signtool verify /pa` and the publisher pin match. **Not done: ships unsigned (owner, 28 November 2026).**
- [x] Update `README.md`, `CHANGELOG.md`, `docs/desktop/capability-matrix.md`, `docs/privacy.md`. **Done 28 November 2026 (0a2bfcfc)** from the drafts; the README's 0.30.0 Availability paragraph is rewritten at publish.
- [x] Create the GitHub release with Riff, Riff+ and the desktop installer. **Published by the owner on 28 November 2026 at 20:11 IST** (v0.40.0 at f3c61008, five files, marked latest).
