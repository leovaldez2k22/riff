# Riff Desktop overnight plan — 27–28 November 2026

Prepared 27 November 2026 (+05:30) in `C:\Volume D\Riff\.claude\worktrees\desktop`, branch `codex/desktop`, HEAD `7c58b746`. Owner asked for every remaining check Claude can run alone, segregated into one night. Results go to `docs/desktop/night-report-2026-11-28.md` and the ticks in `unfinished-acceptance.md` / `release-checklist.md`. Local commits only.

## Before the owner leaves

1. The owner clicks Riff's top bar once (Windows' foreground lock: without it Claude's clicks into Riff are refused). Nothing else is opened on the laptop afterwards; if another window takes the front, the screen block (Stage 1) stops and moves to the morning list.
2. Laptop on power, keep-awake on, speaker volume low. No headphones needed.
3. Riff stays signed in to the Premium account. No sign-in, sign-out, likes, playlist edits or any other account write during the night.

## Rules for the night

- Never push, publish, or create or edit a GitHub release. Stage files by name; never `git add -A`, a bare `git stash`, or `local-fonts/`.
- Never edit `app/`. Never run `gradlew --stop`; never kill java, python, bash or adb broadly; never bind port 8765.
- One build at a time, `-Dorg.gradle.workers.max=2`. Close Riff before compiling. No source edits while a suite or lane runs.
- No new network host or library. Never install an MSI. No password, token or sign-in anywhere.
- Keep the volume low; never touch the full player's volume slider. Never pick another output device (that changes the Windows default).
- The soaked song path stays unchanged: no change to song lookup, decoding, buffering or the mixer. The live route may be changed only inside `LiveHls.kt` and station display code.
- Never re-propose: NVDA checks, the lyrics view play/pause, Wi-Fi sync cross-device checks, the Premium hint for 0.40.0.
- Record a check as passed only when it was actually seen; otherwise record exactly what was seen and why it stopped.
- No song ids, addresses or account data in logs or docs.

## Stage 1 — Screen checks in the running app (21:00–00:30)

Dev run with the FPS log (`run2.log`), driven by computer use at 150 %.

1.1 **Songs table** (acceptance line 327): visible-row covers, sort arrow and header re-sort, "Added" wording, row hover with Play and More, and the rest of the item's list.
1.2 **Account switch and return mid-song** (46abd89f, last untested part): play a Home song to about 0:40, switch to the other saved account with Switch (no sign-in), switch back; the position and dock time continue and the queue belongs to the right account. Stops if any sign-in page appears.
1.3 **Keyboard-only journey** (Task 11.6): Tab/Shift+Tab, arrows, Enter, Escape, Shift+F10 through sidebar, Home, Search, Library, the full player, queue and Settings; focus is always visible and nothing traps it. Reduced motion on and off.
1.4 **Downloaded lyrics** (lines 305–307), network on: download one public song with synced lyrics, check the lyrics without playing, run the disposable-cache cleanup in Settings, then check lyrics and Search → Lyrics phrase search still work. Export it as tagged M4A and read the lyrics tag with a small Python atom reader (no new library). The offline part of 305 is left for the morning.
1.5 Two **station display** findings re-checked and screenshotted before the fixes: the full player's `0:00 / -0:00` on a station and the station menu's "Save on this PC".

## Stage 2 — Station display fixes (00:30–01:30)

Close Riff first. Station only: the full player shows "LIVE" (as the dock) instead of `0:00 / -0:00`; a live song's menu hides "Save on this PC" (and any other download action). Focused tests in the station/menu suites, then re-seen on screen with a station playing. Commit per fix.

## Stage 3 — Worker memory (01:30–02:30)

Why the audio worker sits near 1.1 GB (heap 70/120 MB, the rest native). Read-only investigation in a dev run: `jcmd VM.native_memory summary` with `-XX:NativeMemoryTracking=summary` passed only to the investigation run, `GC.heap_info`, and a song-only vs station comparison. Report the split and a recommendation; no change to the audio path tonight.

## Stage 4 — Paper checks (02:30–03:30)

4.1 Acceptance lines 342, 348, 350: close or reword against the code as it is.
4.2 Release checklist 8, 9, 14, 16: list which merges, Phase 4/5.13/6–8 sessions, UI-01–UI-17 items and parity rows are really still open, with their evidence links; nothing ticked without evidence.
4.3 Draft README, CHANGELOG, capability matrix and privacy updates for the desktop 0.40.0 (live stations, Premium gap noted as known). Drafts committed; the owner reviews before release.

## Stage 5 — Full desktop suite (03:30–05:00)

`:desktop:test` full suite (owner, 21–22 November: one full suite at the end). Fix real failures with a regression test, re-run the affected tests, then the suite once more if time allows.

## Stage 6 — Package and audits (05:00–06:00)

Check `local-fonts/Satoshi-Variable.ttf` against the SHA-256 in `sbom.md`; `:desktop:createDistributable`; `python -I scripts/desktop/audit-phase1-package.py` (8 native DLLs, system imports only, jar hashes); regenerate the `sbom.md` inventory from that image. No MSI install, no signing.

## Stage 7 — Phone PR lane (06:00–07:45)

`python scripts/quality/verify.py --lane pr` for Riff and Riff+, in the background, no edits while it runs. Kotlin daemon heap as in the release-build memory; stop only this lane's own daemons afterwards.

## Stage 8 — Morning report (07:30–07:45)

`night-report-2026-11-28.md`: each stage's result, commits, what was seen, and the owner's list. Update memory. Written and committed **before** Stage 9, so a failed reconnect cannot lose it.

## Stage 9 — Offline lyrics, dead last (07:45–08:00)

Owner, 27 November: last, so it cannot put the rest of the night at risk. Riff is left on the downloaded song from Stage 1.4.
**Offline lyrics** (line 305's offline half; owner's permission, 27 November, to turn Wi-Fi off and on). Turning Wi-Fi off also cuts Claude off, so the offline window is one script: it saves the current Wi-Fi profile name, runs `netsh wlan disconnect` (no admin, no setting changed), restarts Riff offline (`--offline` dev run), opens the downloaded song's lyrics with fixed keys, screenshots every 10 s to the scratchpad, and reconnects with `netsh wlan connect` after at most 4 minutes, in a `finally`. A second, separate process reconnects at 6 minutes in case the first dies. Claude reads the screenshots after reconnecting. If Windows reconnects by itself before Riff has opened, the window is retried once, then left to the owner.
After reconnecting, its result is appended to the report and committed. If Wi-Fi does not come back, everything else is already committed; the owner reconnects in the morning.


## Left for the owner (not run tonight)

- Offline half of the downloaded-lyrics check only if Stage 9 could not get a clean offline window.
- Any Phase 4 / 5.13 / 6–8 screen or listening session Stage 4.2 finds still open.
- Clean-VM work: file associations (11.2), install helper and rollback (11.5), MSI install, non-ASCII profile, data move, offline first run, Start menu, uninstall.
- Code-signing certificate and MSI signing, update host and manifest key, revocation policy.
- Phone release signing password, fresh signed candidates, and the GitHub release (the current draft holds the old hidden-sync build).
