# Handoff: Riff for Windows 0.51.0 (28 December 2026)

For whoever continues without the earlier conversation. Written at 07:00 IST. What 0.51.0 contains is in the [release notes](../release-notes-0.51.0.md); this note says where things stand and what is left.

## Where it stands

- **Folder and branch:** worktree `.claude/worktrees/desktop-0.51`, branch `feature/desktop-0.51`, HEAD `40112ced`. The branch exists only on this laptop: not pushed, merged or tagged.
- **Installed on the owner's laptop:** the build of `40112ced`. The installed `desktop.jar` was compared with that build and is the same.
- **Not in that build:** batch 6, thirteen changed files, **uncommitted** in the worktree (see below).
- **Released:** nothing. The latest Riff for Windows is 0.50.0.

| File | Size | SHA-256 |
|---|---:|---|
| `artifacts/release/0.51.0/Riff-0.51.0.msi` (git ignores this folder) | 115,638,544 B | `59214cf396df80464252d7d9ac48d83d907c0255093bdfd7ea263c382377b5f5` |
| `app/desktop.jar` in it | 66,135,757 B | `16e74a990fcdbb14afccd92e81cfe1cff73227aea6cc95646824884554b047b9` |

## What the owner asked for

On 28 December, just after midnight, the owner asked for an exhaustive check of the installed app: click and play through everything on the dummy account they had signed in to, list what is wrong (also anything that looks off, loads slowly or stutters), fix it in batches rather than one at a time, and repeat for about seven hours. They wanted the latest build installed at the end. That go-ahead covered replacing the build, opening and closing Riff, and playing sound.

Five batches are committed: `2a855d68`, `e289811c`, `fe6ae02a`, `07b0793b`, `40112ced` (the last two carry the same title). The owner stopped the work at about 05:43, during batch 6, and then asked for this handoff.

## Batch 6: written, not committed or installed

It compiles, and its focused tests pass (200 tests, 0 failed). The full suite has not run on it, and none of it has been seen in the app.

- **Podcasts could not be reached** after a show was opened from Search: the rail led back to that show. `PodcastsStage.kt`, `ShellCommands.kt`; test in `SecondClickThroughTest`.
- The show page has the shared back arrow, podcast menu rows have icons, and the speed window no longer explains pitch for podcasts.
- A single month in Encore's all-time chart is no longer one giant block, and its heading may take two lines.
- Notices say "Playlist updated" and "Playlist deleted".
- No focus ring around Home at start until a key is pressed (`RiffRail.kt`).

## What is left, in suggested order

### 1. "Watch video" can play a cover

In the installed build, **Watch video** on Coldplay's "Yellow", opened from Search, plays a 4:51 cover by Gigi Vibes. The release notes say this is fixed; **for this song it is not**.

- **Where:** `officialVideo` in `catalog/MusicVideos.kt`. Batch 5 picks the match whose length is closest to the song's. With no song length it takes YouTube's first match.
- **Likely cause, not confirmed:** the song came from a Search row without a length (`ProviderHomeCard.song` then sets 0). It is also possible that the real video is missing from the results or fails `officialVideoMatches`. Look at the real search answer first.
- **Idea, not written:** without a length, take the match with the most views (`facts.number`), and check that the video rows carry that count. Add the case to `MusicVideosTest`, whose last cover case currently expects the first match when the length is 0.

### 2. Finish the build

Full tests, commit, package, install, then look at batch 6 in the app.

### 3. Fixes in the installed build that nobody has seen working there

They passed their tests only:

- **Reconnect** keeps the music playing.
- Play counts read "3.6B", not "3.6bn", on Home, artist pages and "See all". Check the bars of an artist's Top songs too.
- One **Undo** after removing a download.
- The line just sung stays bright between two lines of lyrics.
- A station opened from the player bar shows its listeners and room.
- The queue's new heading, and its row spacing in a small window.
- **Play** and **Open album** in Encore's close-up; jumping to V in the Library.

### 4. Bring the papers up to date with the final build

- `docs/release-notes-0.51.0.md`, **Checks**: still names `8ccde585`, the old size and hash, and 2,297 tests. Its "Not done" list still includes using the installed app.
- `docs/desktop/sbom.md`, the 0.51.0 section: heading, image size, installer and `desktop.jar`.

## Tests so far

- **Full suite, 28 December:** 2,345 tests, 0 failed, 4 skipped. It ran before the last two changes of batch 5 (the station line and the queue rows); 339 focused tests passed after those.
- **Library module (`:desktop-data:test`):** 146 tests, 0 failed, earlier in the night.
- **Package of `40112ced`:** both audits passed.
- **Not run:** Windows 10, installing over 0.50.0, the eight-hour sound run, a real Jellyfin server, saving a playlist copy to a real account, the Automix recorded test, the phone's PR lane.

## Building and installing

The helper scripts are in two temporary folders that a cleanup can empty: `gt.sh`, `forks.gradle`, `res.py` and `replace.ps1` in `C:\Users\DELL\AppData\Local\Temp\claude\s\855766785308\scratchpad`, and `pack.sh`, `place.sh`, `close.ps1` and `logged.cmd` in `C:\Users\DELL\AppData\Local\Temp\claude\s\010100701579\scratchpad`. Without them:

1. Set `JAVA_HOME`, `GRADLE_USER_HOME` and `ANDROID_HOME` to `jdk-21.0.12.1+1`, `gradle-user-home` and `sdk` in `C:\Volume D\Riff\.toolchain`.
2. **Tests:** `gradlew --offline -PriffDesktop=true :desktop:test :desktop-data:test`. With two test processes (`maxParallelForks = 2` from an init script) it takes about 11 minutes. This laptop does not have the memory for more.
3. **Installer:** `gradlew --offline -PriffDesktop=true :desktop:packageRiffMsi -x :desktop:buildWindowsNative -x :desktop:buildWebView2Native`, then `python -I scripts/desktop/audit-phase1-package.py` and `python -I scripts/desktop/audit-package.py --report artifacts/desktop/package-audit.json`. The result is in `desktop/build/riff-installer/`; copy it to `artifacts/release/0.51.0/Riff-0.51.0.msi` and renew `SHA256SUMS.txt`.
4. **Install:** close Riff, uninstall it, then install the new file. Windows refuses to install one 0.51.0 over another, because both have the same product code. The data in `%LOCALAPPDATA%\Riff\stable` stays.

Things that cost time before: one Gradle build at a time; never `gradlew --stop`, because other sessions share the daemon; do not edit source while it compiles; `HostSnapshot` has as many fields as a constructor can take, so add none.

## State of the owner's PC

- When work stopped, Riff was open and playing the "Yellow" cover, with the PC muted by the owner. At 06:56 it was still running.
- Library was left in list view on Playlists (it was map view on All). "yellow coldplay" may be among the recent searches.
- The night's plays are in the owner's real history, Speed dial and Encore.
- Five accidental clicks, all undone: a like on "Aeroplane", **Always on top** with **Global shortcuts**, the sound mood Focus, **Save listening history** off for under a minute, and Repeat.
- A copy of the Riff data from 00:20, without sign-in files, is in the second temporary folder above, under `data-before\stable`. Restoring it would undo everything since, so only on the owner's word.

## Found, and left as they are

- The YouTube sign-in ended twice, about every two hours. One click on **Reconnect** brought it back.
- YouTube refused songs for part of the night ("confirm you're not a bot"; a VPN was on). It passed by about 03:30. Riff now says so in plain words; the check itself was not worked around.
- A refused song that the user queued themself stops playback. Only Autoplay's own picks are passed over.
- Small things: "Good evening" at 3 to 5 AM; Library's minutes this week include podcasts; clicking the current page in the rail does not scroll to the top; Search's Songs shelf under All includes videos.
- Coloured blocks can still flash on Intel graphics, rarely.

## Decisions that are the owner's

- **Open question:** may Riff renew an ended YouTube sign-in quietly by itself? Not built.
- **Open question:** should a refused song from the user's own queue be passed over too?
- **Needs their yes each time:** pushing, tagging, publishing and merging (project rule), and downloading anything more.
- **After that yes:** merge with `feature/riff-1.0` and into `main`, the phone's PR lane, README links, then one GitHub release together with Android 1.0. The installer must be named exactly `Riff-0.51.0.msi`, and the release must not be a prerelease, or the update check will not find it. Never delete or rename the `models-1` release: Sing downloads its model from it.
- **Another session's work:** the worktree `.claude/worktrees/riff-1.0` and its programs.
- **Already decided:** the current desktop design stays, with no glass and no hover glow; Speed dial pages by its two buttons only; Riff island is set aside.
