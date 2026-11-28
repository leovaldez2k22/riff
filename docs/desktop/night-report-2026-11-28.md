# Riff Desktop night report — 27–28 November 2026

The night ran the plan in [night-plan-2026-11-27.md](night-plan-2026-11-27.md), starting about 23:16 instead of 21:00. Claude worked alone with the owner away, in `C:\Volume D\Riff\.claude\worktrees\desktop` on branch `codex/desktop`. Everything was committed locally; nothing was pushed or published, and no account was written to.

## In short

- **Fixed tonight:**
  - Stations show LIVE and offer no local save.
  - Downloads keep the stream's length, so their lyrics get saved.
  - Lyrics search finds downloads while signed in.
  - One test guard was updated.
  - Docs: acceptance and checklist results, release-doc drafts, the SBOM.
- **Passed:**
  - The downloaded-lyrics M4A export (©lyr tag).
  - The online half of downloaded lyrics.
  - Lyrics cache cleanup with phrase search.
  - The full desktop suite (1,798 tests).
  - The package audit.
  - The font hash.
  - The phone PR lane: PASS_LOCAL on both editions.
- **Found, not fixed (owner's call):**
  - The audio worker's ~730 MB native jump comes from ONNX Runtime's memory arena in the Automix beat model. The fix is one line, but it is in the worker.
  - After an account switch, the dock shows a wrong "Connect the source's Music account" message.
  - The keyboard focus ring is missing at three stops.
- **For the owner:** the list at the end.

## Stage 1 — Screen checks (Claude on screen, dev run)

| Check | Result |
| --- | --- |
| 1.1 Songs table (acceptance) | **Partly.** The sort arrow moves, and Artist then Added re-sort. The Library has 0 songs, so rows, covers, hover and double click could not be seen. Filling it means scanning the owner's Downloads folder, which is left to the owner. |
| 1.2 Account switch and return (46abd89f) | **Position kept:** the song came back at 1:00 and resumed. **Finding:** after each switch the dock shows "Connect the source's Music account to play this track" with Retry, even back on the song's own account; Retry plays it. The message comes from the worker (`AccountAudioUnavailable`), which was off-limits tonight. |
| 1.3 Keyboard journey (Task 11.6) | **Not clean.** Ctrl+K, Tab and Shift+Tab work with a visible ring on most stops, and Enter opens Home. There is no ring after the logo (an empty grey dropdown shows instead), none on the selected "All" chip, and none after Enter navigates to a page. Reduced motion was not walked. |
| 1.4 Downloaded lyrics | **Bug found and fixed:** Home-tile downloads were stored with length 0 and never looked up (2dc96406, 5a72e025). **After the fix:** lyrics were saved without playing, they survived the lyrics-cache Clear, and phrase search found the song once the guest-scope search fix was in (a67d233e). The M4A export carries a 1,643-byte `©lyr` atom. "Timing choices survive an upgrade" was not tested. |
| 1.5 Station display | Before the fix: `0:00 / -0:00` in the full player and "Save on this PC" in the menu. Fixed (15587e37): LIVE in the dock and the full player, and no save. Still seen: the station's full-player menu offers Sing and Playback speed. |

## Stage 2 — Station display fixes

Commit 15587e37, with `LiveStationDisplayTest`. Seen on screen afterwards with the Lofi Girl station.

## Stage 3 — Worker memory

| State | Worker private | Java-tracked (NMT) |
| --- | ---: | ---: |
| Idle | 267 MB | 243 MB |
| Local download playing | 272 MB | 245 MB |
| Streamed song, first minute | 281 MB | 252 MB |
| Right after the first streamed track change | 995 MB | 267 MB |
| The next 5 minutes, every 30 s | 1,039–1,060 MB | 311–333 MB |

- **Not a leak:** it is one jump of about 730 MB of native memory, then flat.
- **Cause:** the Automix beat model in ONNX Runtime keeps its peak memory in its CPU arena.
- **Isolated probe** (the real `DesktopBeatRuntime` and model, 1,500 frames): one run adds 440 MB, which stays through runs 2–4 and is freed only when the session closes (826 → 143 MB).
- **Raw session, three runs each:**

| Setting | Private memory before → after | Time per run |
| --- | --- | --- |
| Arena on (today) | 403 → 1,068 MB (+665) | 2.6–3.0 s |
| Arena off | 399 → 401 MB (+2) | 2.7–2.8 s, first run 3.9 s |
| Arena and memory pattern off | 396 → 400 MB | 3.6–3.8 s |

**Recommendation:** add `options.setCPUArenaAllocator(false)` in `desktopCpuOrtSession` (`automix/DesktopBeatRuntime.kt:11`). It should bring the worker from about 1.05 GB to about 330 MB while playing, at the same speed after the first run. The same helper serves the second approved model. This is in the worker, so it was not changed tonight. Under the soak rule, an audio change needs a soak re-run, so the owner decides whether it goes in 0.40.0 and with what run.

**Done 28 November 2026 (owner: "turn that memory setting off now and re-run the soak"):** 78819694 turns the arena off. The probe now stays at 153 MB after four runs (826 MB before). Soak run 3 passed all eight hours (50bee06b). The same check in the app, with the same songs as on 27 November:

| State | Arena on (27 Nov) | Arena off (28 Nov) |
| --- | ---: | ---: |
| Idle | 267 MB | 376 MB |
| Streamed song, first minute | 281 MB | 393 MB |
| After the first streamed track change, next 5 minutes every 30–35 s | 995–1,060 MB | 441–453 MB, one reading of 779 MB that was back to 449 MB 35 s later |

With the arena off, a beat run's peak is given back as soon as the run ends, and the worker stays near 445 MB. Idle was about 110 MB higher than the night before; that is not explained by this change and was not looked into.

## Stage 4 — Paper checks

- **Acceptance:**
  - Live streams entry ticked: the gate passed and the display is fixed.
  - SABR-off-signed-in entry ticked: the 27 November signed-in songs played with `sabrAllowed=false`.
  - The not-ported prewarm entry is no longer a 0.40.0 checkbox.
- **Release checklist items 8, 9, 14 and 16** (all still open, with details in the checklist):
  - 8: `desktop/foundation` and `main` have diverged (52 and 585 commits), so a merge is needed. (Corrected 28 November: the desktop branch is `desktop/foundation`; `codex/desktop` is the phone branch, `main` plus 0e59f875.)
  - 9: many PLAN Phase 4, 6, 7 and 8 boxes are unticked although several were seen in owner sessions; reconcile them together.
  - 14: there is no per-ID receipt for UI-01 to UI-17.
  - 16: 14 parity rows are still `to do`, for account and sign-in, tokens, the provider and the updater.
- **Release-doc drafts:** [release-doc-drafts-0.40.0.md](release-doc-drafts-0.40.0.md) (9c737ea5), to apply after the merge.

## Stage 5 — Full desktop suite

- **First run:** 1,798 tests, 1 failure. `ActorNonBlockingTest` counted a third `runBlocking` in the worker, which the live-station route added. The allowed list was updated (e9691834).
- **Second run** (`--rerun-tasks`): 1,798 tests, 0 failures, 1 skipped (the Kyant timing spike, skipped by design).

## Stage 6 — Package and audits

- The Satoshi SHA-256 matches `sbom.md`.
- `createDistributable` built, with no "uses Inter" warning.
- The audit passed: 8 native libraries, 90 jars.
- The SBOM was regenerated (39a68908).
- `riff_audio.dll` gets a new hash on every rebuild although its source is unchanged since 14 November. Record the release build's own hash.

## Stage 7 — Phone PR lane

`python scripts/quality/verify.py --lane pr --offline` on `main` at 0e59f875 (the phone's 0.40.0; the desktop branch lacks `main`'s last 52 commits), 00:47–01:27: **PASS_LOCAL**, every check passed (script-tests, static, build, artifactIdentity, jvm, lint, release-content, apk, solver-seam) for Riff and Riff+. No daemons of its own were left running.

## Commits tonight

- `15587e37` Live stations show LIVE instead of a clock and offer no local save
- `2dc96406` Downloads keep the stream's length so their lyrics are saved
- `5a72e025` Downloaded lyrics retry a song once its length is known
- `a67d233e` Lyrics search finds downloads while signed in
- `3f63e40f` Record the night's screen checks: lyrics, export, stations, account switch, keyboard
- `d7c81c83` Paper checks: close three acceptance lines, list what release items 8, 9, 14, 16 still need
- `9c737ea5` Draft the desktop 0.40.0 release-doc text for owner review
- `e9691834` Allow the worker's live-station runBlocking in the actor guard
- `39a68908` Regenerate the SBOM inventory from tonight's packaged image
- `23404ac6` Tick the suite, font, package audit, phone lane and SBOM checks with tonight's evidence

## For the owner

1. **Worker memory:** done 28 November: the arena is off (78819694) and soak run 3 passed (50bee06b).
2. **Guest-scope lyrics search** (a67d233e): kept (owner, 28 November).
3. **Songs table rows:** fill the Library (scan a folder) and look at rows, covers, hover and double click.
4. **The account-switch dock message** and the three missing focus rings: fix them for 0.40.0 or not.
5. **Merge `desktop/foundation` with `main`** (release item 8), then apply the doc drafts. Seven phone commits from 23–25 November (171cc0f1 raw TCP sync and the live-test fixes) are only on `desktop/foundation`, so the signed phone APKs from 0e59f875 lack them: rebuild after the merge.
6. **Reconcile the PLAN Phase 4–8 boxes and UI-01 to UI-17** with what the owner sessions saw.
7. **Clean-install checks, Windows 10** (no machine; the owner's decision is still pending), **signing, the update host and key, the revocation policy, the phone signing password and the GitHub release.**
8. **Stage 9 offline lyrics:** passed (below); nothing left for the owner there.

## Stage 9 — Offline lyrics

Run after this report was committed, at 01:30, because Stages 1–8 had finished early. The Wi-Fi was off from 01:31:04 to about 01:34 (209 s window; the script logged a disconnected state and no reachable host). In that window Riff was restarted from scratch with Gradle offline, came back on the downloaded Borderline (paused), was brought to the front and got Ctrl+Shift+L. Screenshots every 10 s show the lyrics view with the song's synced lines ("Gone a little far…"), the source label "Better Lyrics" and the timing tools. With no network these can only come from the downloaded copy. **The offline half passes.** Romanisation was not exercised (an English song). Wi-Fi reconnected through the script's second reconnect request; the 6-minute watchdog was stopped afterwards, since it was no longer needed. One more sighting before the window: a plain restart of Riff (no account switch) also showed the "Connect the source's Music account to play this track" toast, so that finding is not limited to account switches.
