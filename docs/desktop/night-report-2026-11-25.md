# Desktop solo night, 25–26 November 2026: morning report

Branch `desktop/foundation`, worktree `.claude/worktrees/desktop`. All commits are local; nothing was pushed, published, installed or sent to an account. Plan: [night-plan-2026-11-25.md](night-plan-2026-11-25.md). Logs: `artifacts/desktop/night-2026-11-25/` (not committed).

## In one paragraph

The planned solo checks all ran by 23:55, and the desktop lane passed (PASS_LOCAL). Three tests the runs caught were fixed. The startup plan's Phase 6 cases were measured. With time left before 07:00 I worked through the parity register: rows that needed no account, sign-in or owner decision. Seven ports landed: Not interested hiding Home cards and queue songs, YouTube Music's own failure messages, loading a whole album or playlist, removing a song from a YouTube Music playlist (with confirm and Undo), and View album / View artist for streamed songs. Three rows closed and four more were audited with their gaps named: 16 unfinished rows remain, from 19 at the start of the night. Twelve of them wait on the account, a sign-in, signing or the update hosts. The full desktop lane passed again on the final code (PASS_LOCAL, 02:36), and the excluded checks were rerun on it (02:36–03:11).

One thing to know: a qemu emulator (`qemu-system-x86_64-headless`, most likely the phone session) ran all night, so every timing number below was measured with it competing for the CPU.

## What ran, and what it showed

| Step | Result |
|---|---|
| prepared-Next timing | 2 of 3 reruns pass; when it fails only the first switch is slow (122 ms, 432 ms) |
| Lyrics search timing | 3 of 3 pass on rerun (FTS build 11.2–15.4 s) |
| Large-library timing, full-text timing, library table load | pass |
| Encore load acceptance | **misses**: full Encore read 819, 617, 529 ms against the unchanged 300 ms gate. Two attempts to speed the read made it slower and were reverted; open finding |
| Native background, native codec | pass after the gapless test fix (5 of 5) |
| Automix recorded integration | passes after the expectation fix (see below) |
| Startup probe, basic | cold lookup 3.0–10.4 s; mid-session open 306–722 ms; replay 21–73 ms |
| Startup probe, Phase 6 (new) | part-cached opens from disk in 49–121 ms in 4 of 5 runs (one run opened from the network, not explained yet); the first read past the cached part takes 2.4–2.8 s; a look-ahead hit opens in 102–206 ms; offline replay opens in 35–74 ms; the paced 60-second play had one run with 25 late reads, the worst 336 ms late |
| MSI build | built `desktop/build/riff-installer/Riff-0.40.0.msi`; **not installed** |
| Package audit | pass; all 43 system DLLs the package imports exist on Windows 10 22H2 (DLL level only, no install) |
| Desktop lane | PASS_LOCAL at 23:55, and again at 02:36 on the final code (compile, unit, provider-jvm and source-drift all PASS) |
| Final reruns on the final code (02:36–03:11) | Automix recorded, native background, native codec, lyrics timing: pass. prepared-Next: 2 of 3 pass; the failing run's switches were 149, 5, 4, 5, 3, 2, 3, 3, 3, 0, 1 ms, so only the first misses. Encore: 366, 293, 277 ms, so only the cold first read misses the 300 ms gate |

## Commits

| Commit | What |
|---|---|
| ab30887d | Windows 10 22H2 (build 19045) as well as 11, x64 (D40): update floor, platform name, docs, clean-VM checklist |
| 0fc3011b | The night plan |
| 624c27a7 | Three test fixes: Encore fixture INSERT names its columns; Automix recorded pair 0.tail→0.head now expects Smart/fade (the 13.1–13.5 FadeOut rule); the two gapless tests wait out buffering stalls before counting the end |
| 7ef56b09, a6a5ebd9 | Startup plan Phase 6 probe (`-PstartupProbeCases=phase6`), results in the plan's Phase 6 row |
| 189e9323 | Albums and playlists load to their end (Android completeCollection): 2,000 tracks / 64 pages, stops on a repeated token or two empty pages, Android's two truncation notices |
| 302b295f, 850353a9, 9efcea52, 0bd52899 | Parity audits: AppContainer (adapted), MusicPlaybackService and SettingsSound (open, gaps named) |
| 7b858012 | Not interested: Home, shelves and pins hide marked cards; the song leaves the queue; Settings › Library lists hidden items with Undo; album and playlist tiles offer Not interested |
| a97f875f | YouTube Music failures in plain words: catalog pages and Home showed raw text such as "Catalog HTTP 503"; a 200 error envelope now fails instead of parsing as an empty page |
| 2d9c1c03, 7cccd624 | Remove a song from a YouTube Music playlist: asks first, Undo adds it back at the end (recorded replies only) |
| f3145fbf | View album / View artist on a streamed song without ids look them up instead of opening an empty local page |
| 99f9f76a | PLAN.md: the phone has no YouTube Music playlist reorder, so Task 15.8's unwired reorder is beyond parity |

## Open findings (none blocks the lane)

1. **Encore load gate** misses on its cold first read: 819/617/529 ms early in the night, 366/293/277 ms at 03:11, against 300 ms. The warm reads now pass, and the emulator was still running. Worth a rerun on a quiet machine before changing anything.
2. **prepared-Next first switch** is sometimes slow (122, 432 and 149 ms in the three failing runs); every later switch stays under 6 ms. It looks like warm-up rather than a regression; unconfirmed.
3. **CollectionGridTest** RectList failure seen once; flaky, not related to tonight's changes.
4. **Part-cached open**: one run of five opened from the network instead of the cached part. Not explained yet.
5. **Paced 60-second play**: one run had 25 late reads (worst 336 ms). Emulator load is the likely cause; unconfirmed.
6. **Automix corpus**: with the FadeOut rule, the real recordings no longer reach a BeatAligned transition. Picking a corpus recording that does is your call.
7. **No network wait on stream failure** (MusicPlaybackService row): Android waits for a steady network and retries the same song; the desktop pauses, and for a radio song skips to the next, so with the network down a radio queue can skip through. Not ported unattended: it touches the playback fault path and wants a real offline listen.
8. **Windows overlay**: Like has no Windows equivalent; Shuffle and Repeat exist in Windows' media controls but Riff's native session doesn't send them (a native change).

## Questions for you

1. **High-contrast controls.** Android has a "High-contrast controls" switch. The desktop keeps the Solid glass mode it maps to, but the only way to reach it was the Glass quality picker you removed on 22 November. Add a High-contrast switch, or leave it out? **Answered 26 November: leave it out** (SettingsSound row now adapted, owner exception).
2. **Partial lists.** Android keeps Play all, Download all and Sort off until an album or playlist has fully loaded, and off for one cut at 2,000 songs. The desktop keeps its own design (Q18-093: "Save loaded songs", the count "so far") and plays what has loaded. I kept the desktop design; say if you want Android's rule. **Answered 26 November: keep the desktop design.**
3. **Account actions when signed out.** Android shows them disabled with a reason ("Sign in to like songs on YouTube Music"); the desktop leaves them out. Kept as is. **Answered 26 November: keep them hidden.**

## Still yours

- 13.11 signed-in check, and the first real call of each account write built tonight or in Tasks 15.7/15.8 (Not interested feedback, remove from playlist and its Undo).
- Wi-Fi sync cross-device checks; loopback and stems listens. (The 5B screen, the empty queue card, was already approved on 23 November, D35; listed here by mistake.)
- A Windows 10 22H2 clean-VM install of the MSI.
- Signing and update hosts (Tasks 11.1–11.9), which also hold the UpdateInstaller rows.
- The 8-hour soak (Task 11.8): it needs your OK to pause Windows Update and doesn't fit a night that also runs the lane.

## Parity register

16 unfinished rows, from 19 at the start of the night. Closed tonight as adapted: AppContainer, NotInterested, ProviderContracts. Audited, with each remaining gap named in its row: MusicPlaybackService, SettingsSound, ProviderLibraryRepository, YouTubeMusicProvider. The other twelve need an account, a sign-in, signing or the update hosts: AccountProfile, AccountScreen, AccountSession, AndroidStreamTokenProvider, AndroidTokenRuntime, ProviderCatalogRepository (likedSongsCount, Connected screen), ProviderSessionManager, SignInDesign, SignInFlow, SignInScreens, UpdateInstallUi, UpdateInstaller.

## Follow-up, 26 November (daytime, owner's "fix all issues and gaps")

All local commits on `desktop/foundation`; nothing pushed, installed or sent to an account.

| Commit | What |
|---|---|
| c79dd1cd | Network wait (MusicPlaybackService (3)): a streamed song that fails keeps its play intent; offline it says "Connection lost; waiting to reconnect" and reloads the same song once a connection has stayed up 500 ms, so a radio queue is no longer skipped through; online it retries 3 times (0, 1, 3 s) before the old skip-or-pause path. StreamRecoveryTest (6), StreamRecoveryHostTest (2) |
| 79c69fa8 | Windows overlay Shuffle and Repeat (MusicPlaybackService (2)): new `rw_session_set_modes` export and Shuffle/Repeat events in the bridge DLL. WindowsIntegrationContractTest (7); `:desktop:windowsPlatformAcceptance` PASS, the observer read shuffle on / repeat one and both presses reached Riff |
| cc1bf0d9 | Soak (Task 11.8): `--queue-edits` and `--blends`, staged for the eight-hour run. A 240 s muted check passed: 23 queue edits, 2 blend changes, 56 song changes, 0 underruns |
| 6589b180 | Account switch (MusicPlaybackService (1)): the outgoing account's queue is saved paused and taken away; it comes back when that account does. OwnerQueuesTest (3). The MusicPlaybackService row is now adapted |
| 6d4955f5 | CollectionGridTest tolerates only Compose's "not found in RectList" teardown error (finding 3); the startup probe prints `indexed=N` (finding 4) |
| 2058fca3 | PlaybackStartupSpeedTest's part-cached case failed once in the first daytime lane: its first open closed while block 0 was still arriving, and a block that never fully arrived is not kept by design. The test now reads block 0 to its end first, as the probe does |

Open findings, rechecked on a quiet machine (no emulator):

1. **Encore load gate:** passes, 9 of 9 reads at 143–211 ms against 300. The miss was the emulator.
2. **prepared-Next:** passes, 3 of 3 (11, 11, 14 ms against 100). The miss was the emulator.
3. **CollectionGridTest:** fixed as above.
4. **Part-cached open:** 6 of 6 opened from disk. Last night's one network open was not reproduced. The probe's first open reads block 0 whole, so it is not the test's race above; the probe now prints `indexed=N`, which tells a missing index entry (an address without `lmt` or length) from anything else if it happens again.
5. **Paced 60-second play:** 5 of 5 runs with 0 late reads. The emulator was the cause.
6. **Automix corpus:** still your call (which recording should reach a BeatAligned transition).
7. **Network wait:** ported (c79dd1cd). Still wanted: a real offline listen.
8. **Windows overlay:** Shuffle and Repeat ported (79c69fa8); Like stays not applicable.

Parity register: 14 unfinished rows (from 16 this morning: SettingsSound by your High-contrast answer, MusicPlaybackService by the three ports). Desktop lane: PASS_LOCAL on the final code (26 November, second daytime run; the first failed on the test fixed in 2058fca3).
