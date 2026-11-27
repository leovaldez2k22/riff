# Riff desktop 0.40.0 release checklist

PLAN.md Task 11.9. Drafted 20 November 2026 (overnight). Claude does not publish: every box below that signs, uploads or pushes is the owner's.
0.40.0 ships as one GitHub release with Riff, Riff+ and the desktop installer (D20).

## Before the candidate

- [ ] Automix overhaul, cache reduction, Wi-Fi sync and misc updates merged, in that order (0.40.0 scope, 14 November).
- [ ] Phases 6–8 owner screen and listening sessions done; Phase 4 and Task 5.13 physical checks done.
- [ ] Task 11.2 file associations: only accepted codecs, nothing taken over silently; "Open with Riff" reaches the running instance on a clean VM.
  - Build the installer with `:desktop:packageRiffMsi` (output `desktop/build/riff-installer/`), never Compose's `packageMsi`, whose installer lacks the native DLLs and the audio worker.
- [ ] Task 11.5 install helper and rollback tested with test keys on a clean VM. Updating stays disabled until this passes.
- [ ] Task 11.6 keyboard-only journey and reduced motion (offscreen audits pass); the NVDA journey is dropped (owner, 27 November: it will not happen; earlier optional, PLAN.md D38). **Night of 27 November 2026 (Claude on screen):** Ctrl+K focuses search; Tab and Shift+Tab move through chips, the close X, the logo, mood cards and the sidebar with a visible pink ring; Enter on the sidebar's Home opens it. Not clean: no ring at the stop after the logo (the search field shows an empty grey dropdown), on the selected "All" chip, and after Enter navigates to a page (focus is invisible). Reduced motion not walked. Stays open.
- [ ] Task 11.7 screen acceptance: UI-01 to UI-17 have evidence or a recorded hold.
- [ ] Task 11.8 final eight-hour soak after the last audio change: PASS, 0 unexplained underruns, flat heap and handles.
- [ ] Parity register has no `to do`.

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
