# Riff desktop 0.40.0 release checklist

PLAN.md Task 11.9. Drafted 20 November 2026 (overnight). Claude does not publish: every box below that signs, uploads or pushes is the owner's.
0.40.0 ships as one GitHub release with Riff, Riff+ and the desktop installer (D20).

## Before the candidate

- [ ] Automix overhaul, cache reduction, Wi-Fi sync and misc updates merged, in that order (0.40.0 scope, 14 November). **Paper check, night of 27 November 2026:** the four phone pieces are on `main` (0.40.0 notes, final PR lane 480be4c4, Android 11 00403a78, sync shown 0e59f875). `codex/desktop` and `main` have diverged: 52 `main` commits are not on the desktop branch and 585 desktop commits are not on `main`. Open until the owner merges them (no merge was made tonight).
- [ ] Phases 6–8 owner screen and listening sessions done; Phase 4 and Task 5.13 physical checks done. **Paper check, night of 27 November 2026 (PLAN.md):** still unticked there: Phase 4 Tasks 4.3, 4.5, 4.7, 4.9, 4.10, 4.12 (overlay, keys/headset, WM_APPCOMMAND keep-or-delete, Explorer restart, visible close-to-tray, powercfg); Task 5.13 (Snap hover and Win+Z **passed 27 November** in `unfinished-acceptance.md`, so only the real HWND lifecycle note is left); Phase 6 Tasks 6.1–6.17, Phase 7 Tasks 7.1–7.10, Phase 8 Tasks 8.1–8.7, each held on a screen, Native or listening acceptance (7.9 output switching **passed 27 November**; 7.6 loopback correlation needs the machine alone). Many of these were seen in the 22–27 November owner sessions but the PLAN boxes were never ticked against them; reconciling them is a morning job with the owner.
- [ ] Task 11.2 file associations: only accepted codecs, nothing taken over silently; "Open with Riff" reaches the running instance on a clean VM.
  - Build the installer with `:desktop:packageRiffMsi` (output `desktop/build/riff-installer/`), never Compose's `packageMsi`, whose installer lacks the native DLLs and the audio worker.
- [ ] Task 11.5 install helper and rollback tested with test keys on a clean VM. Updating stays disabled until this passes.
- [ ] Task 11.6 keyboard-only journey and reduced motion (offscreen audits pass); the NVDA journey is dropped (owner, 27 November: it will not happen; earlier optional, PLAN.md D38). **Night of 27 November 2026 (Claude on screen):** Ctrl+K focuses search; Tab and Shift+Tab move through chips, the close X, the logo, mood cards and the sidebar with a visible pink ring; Enter on the sidebar's Home opens it. Not clean: no ring at the stop after the logo (the search field shows an empty grey dropdown), on the selected "All" chip, and after Enter navigates to a page (focus is invisible). Reduced motion not walked. Stays open.
- [ ] Task 11.7 screen acceptance: UI-01 to UI-17 have evidence or a recorded hold. **Paper check, night of 27 November 2026:** `phase-3-night-acceptance.md` holds the seventeen journeys but no PASS/FAIL/HELD receipt per ID: UI-06 has a bounded rerun pass (maximize/expanded/restart variants open); UI-15/UI-16 have partial Encore evidence (story PNG save held by automation); the rest have none recorded. Open.
- [ ] Task 11.8 final eight-hour soak after the last audio change: PASS, 0 unexplained underruns, flat heap and handles.
- [ ] Parity register has no `to do`. **Paper check, night of 27 November 2026:** `parity-register.py` reports 330 Android files, none missing, **14 `to do` rows**: account and sign-in (AccountProfile, AccountScreen, AccountSession, SignInDesign, SignInFlow, SignInScreens, ProviderSessionManager), tokens (AndroidStreamTokenProvider, AndroidTokenRuntime), provider (ProviderCatalogRepository, ProviderLibraryRepository, YouTubeMusicProvider) and the updater (UpdateInstallUi, UpdateInstaller, waiting on Tasks 11.4–11.5). Open.

## Lanes (Claude can run these)

- [ ] `.\gradlew.bat -PriffDesktop=true :desktop:test` — full suite passes.
- [ ] `local-fonts/Satoshi-Variable.ttf` is on the build machine with the SHA-256 in `docs/desktop/sbom.md`, and the build log has no "uses Inter" warning (owner, 21 November 2026: the font stays out of git under its licence).
- [ ] `:desktop:createDistributable`, then `python -I scripts/desktop/audit-phase1-package.py` — 8 native DLLs, system imports only, jar hashes written.
- [ ] `python scripts/quality/verify.py --lane pr` for the phone editions (Riff and Riff+).
- [ ] `docs/desktop/sbom.md` inventory regenerated from the final image.

## Owner decisions (D11)

- [ ] Code-signing certificate and who holds it; its SHA-256 recorded as the publisher pin (plus the next one during a rotation).
- [ ] Update host(s) for the allow-list, and the update-manifest signing key (kept off this laptop's repo).
- [ ] Revocation policy for installs: `Online` is the default.

## Clean-VM install (Windows 10 22H2 x64 and Windows 11 x64)

Run the list on both. Windows 10 (owner, 25 November 2026) needs a Windows 10 22H2 machine or VM; this laptop runs Windows 11 and has no Hyper-V or Sandbox. On Windows 10 also check: square window corners and no Snap Layouts (expected), media keys and the lock-screen media card (SMTC), sign-in with and without the WebView2 runtime, and Wi-Fi sync discovery (DNS-SD).

Read-only check, 25 November 2026 (night, from the package audit of the 0.40.0 image): the eight packaged native libraries import 43 system DLLs, and every one ships with Windows 10 22H2 (Win32 DLLs, the UCRT `api-ms-win-crt-*` sets, and the WinRT core sets, which date from Windows 8). That covers DLLs, not individual functions or WinRT classes: a Windows 11-only call would show only on a real Windows 10 run.


- [ ] Install the MSI as a standard user; no admin prompt beyond what MSI requires.
- [ ] Profile with a non-ASCII user name: data lands in `%LOCALAPPDATA%\Riff\stable\`.
- [ ] Existing data from an earlier build moves there once and nothing else is deleted.
- [ ] Offline first run opens and plays a local file.
- [ ] Start-menu entry and icon correct; no desktop shortcut.
- [ ] Uninstall asks whether to keep data, and honours the answer.

## Publish (owner only)

- [ ] Sign the MSI; confirm `signtool verify /pa` and the publisher pin match.
- [ ] Update `README.md`, `CHANGELOG.md`, `docs/desktop/capability-matrix.md`, `docs/privacy.md`.
- [ ] Create the GitHub release with Riff, Riff+ and the desktop installer.
